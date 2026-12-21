package dev.pi.module.audit;

import dev.pi.api.module.ModuleContext;
import dev.pi.api.module.PiModule;
import dev.pi.api.schedule.Scheduler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;

public final class AuditModule implements PiModule {

    private static final Logger LOG = LoggerFactory.getLogger("pi.audit");

    private final ConcurrentLinkedQueue<AuditEntry> queue = new ConcurrentLinkedQueue<>();
    private final AtomicBoolean autoPurgeRunning = new AtomicBoolean();

    private volatile ModuleContext ctx;
    private volatile AuditStore store;
    private volatile Scheduler scheduler;
    private volatile AuditListener listener;
    private volatile boolean enabled;
    private volatile boolean logBlocks = true;
    private volatile boolean logContainers = true;
    private volatile boolean logCommands = true;
    private volatile boolean logSessions = false;
    private volatile boolean logEconomy = true;
    private volatile int pageSize = 10;
    private volatile int batchLimit = 100;
    private volatile int retentionDays = 30;
    private volatile CompletableFuture<Void> ready = CompletableFuture.completedFuture(null);
    private CompletableFuture<Void> flushChain = CompletableFuture.completedFuture(null);
    private Scheduler.RepeatingTask flushTask;
    private Scheduler.RepeatingTask purgeTask;

    @Override
    public String id() {
        return "audit";
    }

    public dev.pi.api.message.MessageService messages() {
        return ctx.messages();
    }

    @Override
    public void onRegister(ModuleContext ctx) {
        this.ctx = ctx;
        this.store = new AuditStore(ctx.storage().namespace("audit"));
        this.scheduler = ctx.scheduler();
        ctx.commands().registerSubcommand(this, "pi", AuditCommands.build(this));
    }

    @Override
    public void onEnable(ModuleContext ctx) {
        this.ctx = ctx;
        logBlocks = ctx.config().getBoolean("log.blocks", true);
        logContainers = ctx.config().getBoolean("log.containers", true);
        logCommands = ctx.config().getBoolean("log.commands", true);
        logSessions = ctx.config().getBoolean("log.sessions", false);
        logEconomy = ctx.config().getBoolean("log.economy", true);
        pageSize = Math.max(1, ctx.config().getInt("lookup.page_size", 10));
        batchLimit = Math.max(1, Math.min(1000, ctx.config().getInt("rollback.batch_limit", 100)));
        retentionDays = ctx.config().getInt("retention_days", 30);

        ready = store.init().exceptionally(error -> {
            ctx.logger().error("audit storage init failed", error);
            return null;
        });
        listener = new AuditListener(this);
        ctx.events().register(this, listener);
        flushTask = ctx.scheduler().repeatOnServer(this, 20, this::flushNow);
        if (retentionDays > 0) {
            ready.thenCompose(ignored -> autoPurge());
            purgeTask = ctx.scheduler().repeatOnServer(this, 6 * 60 * 60 * 20, this::autoPurge);
        }
        enabled = true;
        ctx.logger().info("audit enabled (blocks={}, containers={}, commands={}, sessions={}, economy={}, retention={}d)",
                logBlocks, logContainers, logCommands, logSessions, logEconomy, retentionDays);
    }

    @Override
    public void reloadConfig(ModuleContext ctx) {
        logBlocks = ctx.config().getBoolean("log.blocks", true);
        logContainers = ctx.config().getBoolean("log.containers", true);
        logCommands = ctx.config().getBoolean("log.commands", true);
        logSessions = ctx.config().getBoolean("log.sessions", false);
        logEconomy = ctx.config().getBoolean("log.economy", true);
        pageSize = Math.max(1, ctx.config().getInt("lookup.page_size", 10));
        batchLimit = Math.max(1, Math.min(1000, ctx.config().getInt("rollback.batch_limit", 100)));
        int newRetention = ctx.config().getInt("retention_days", 30);
        if (newRetention != retentionDays) {
            retentionDays = newRetention;
            if (purgeTask != null) {
                purgeTask.cancel();
                purgeTask = null;
            }
            if (retentionDays > 0 && ready != null) {
                ready.thenCompose(ignored -> autoPurge());
                purgeTask = ctx.scheduler().repeatOnServer(this, 6 * 60 * 60 * 20, this::autoPurge);
            }
        }
        ctx.logger().info("audit config reloaded (blocks={}, containers={}, commands={}, sessions={}, economy={}, retention={}d)",
                logBlocks, logContainers, logCommands, logSessions, logEconomy, retentionDays);
    }

    @Override
    public void onDisable(ModuleContext ctx) {
        enabled = false;
        if (flushTask != null) {
            flushTask.cancel();
            flushTask = null;
        }
        if (purgeTask != null) {
            purgeTask.cancel();
            purgeTask = null;
        }
        if (listener != null) {
            ctx.events().unregisterAll(this);
            listener = null;
        }
        flushNow();
    }

    public CompletableFuture<Void> autoPurge() {
        if (retentionDays <= 0 || !autoPurgeRunning.compareAndSet(false, true)) {
            return CompletableFuture.completedFuture(null);
        }
        long cutoff = System.currentTimeMillis() - retentionDays * 86_400_000L;
        return ready.thenCompose(ignored -> store.countOlderThan(cutoff))
                .thenCompose(count -> {
                    if (count <= 0) {
                        return CompletableFuture.completedFuture(null);
                    }
                    return store.deleteOlderThan(cutoff, 5000).thenCompose(deleted -> {
                        AuditRecord record = new AuditRecord(
                                -1L,
                                System.currentTimeMillis(),
                                "purge",
                                null,
                                "System",
                                "minecraft:overworld",
                                0, 0, 0,
                                "deleted=" + deleted,
                                null,
                                null,
                                "cutoff=" + cutoff,
                                "system",
                                false,
                                null
                        );
                        LOG.info("auto purge removed {} records older than {}d", deleted, retentionDays);
                        return store.insertBatch(List.of(AuditEntry.simple(record)));
                    });
                })
                .whenComplete((ignored, error) -> {
                    autoPurgeRunning.set(false);
                    if (error != null) {
                        LOG.error("auto purge failed", error);
                    }
                });
    }

    public void enqueue(AuditRecord record) {
        enqueue(AuditEntry.simple(record));
    }

    public void enqueue(AuditEntry entry) {
        if (enabled) {
            queue.add(entry);
        }
    }

    public CompletableFuture<Void> flushNow() {
        synchronized (this) {
            flushChain = flushChain
                    .exceptionally(error -> null)
                    .thenCompose(ignored -> ready)
                    .thenCompose(ignored -> {
                        List<AuditEntry> batch = drain();
                        return batch.isEmpty() ? CompletableFuture.completedFuture(null) : store.insertBatch(batch);
                    });
            return flushChain;
        }
    }

    private List<AuditEntry> drain() {
        List<AuditEntry> batch = new ArrayList<>();
        AuditEntry entry;
        while ((entry = queue.poll()) != null) {
            batch.add(entry);
        }
        return batch;
    }

    public AuditStore store() {
        return store;
    }

    public Scheduler scheduler() {
        return scheduler;
    }

    public CompletableFuture<Void> ready() {
        return ready;
    }

    public int pageSize() {
        return pageSize;
    }

    public int batchLimit() {
        return batchLimit;
    }

    public int retentionDays() {
        return retentionDays;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public boolean logBlocks() {
        return logBlocks;
    }

    public boolean logContainers() {
        return logContainers;
    }

    public boolean logCommands() {
        return logCommands;
    }

    public boolean logSessions() {
        return logSessions;
    }

    public boolean logEconomy() {
        return logEconomy;
    }
}