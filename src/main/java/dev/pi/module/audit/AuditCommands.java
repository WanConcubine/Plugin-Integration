package dev.pi.module.audit;

import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.pi.api.message.MessageService;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.level.block.state.BlockState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Consumer;

public final class AuditCommands {

    private static final Logger LOG = LoggerFactory.getLogger("pi.audit");

    private AuditCommands() {
    }

    public static LiteralArgumentBuilder<CommandSourceStack> build(AuditModule module) {
        LiteralArgumentBuilder<CommandSourceStack> lookup = Commands.literal("lookup")
                .executes(ctx -> lookup(module, ctx.getSource(), ""))
                .then(Commands.argument("filter", StringArgumentType.greedyString())
                        .executes(ctx -> lookup(module, ctx.getSource(),
                                StringArgumentType.getString(ctx, "filter"))));

        LiteralArgumentBuilder<CommandSourceStack> batch = Commands.literal("batch")
                .executes(ctx -> previewBatch(module, ctx.getSource(), ""))
                .then(Commands.literal("confirm")
                        .executes(ctx -> executeBatch(module, ctx.getSource(), ""))
                        .then(Commands.argument("filter", StringArgumentType.greedyString())
                                .executes(ctx -> executeBatch(module, ctx.getSource(),
                                        StringArgumentType.getString(ctx, "filter")))))
                .then(Commands.argument("filter", StringArgumentType.greedyString())
                        .executes(ctx -> previewBatch(module, ctx.getSource(),
                                StringArgumentType.getString(ctx, "filter"))));

        LiteralArgumentBuilder<CommandSourceStack> rollback = Commands.literal("rollback")
                .then(Commands.argument("id", LongArgumentType.longArg(1))
                        .executes(ctx -> previewRollback(module, ctx.getSource(),
                                LongArgumentType.getLong(ctx, "id")))
                        .then(Commands.literal("confirm")
                                .executes(ctx -> rollback(module, ctx.getSource(),
                                        LongArgumentType.getLong(ctx, "id"), false))
                                .then(Commands.literal("force")
                                        .executes(ctx -> rollback(module, ctx.getSource(),
                                                LongArgumentType.getLong(ctx, "id"), true)))))
                .then(batch);

        LiteralArgumentBuilder<CommandSourceStack> purge = Commands.literal("purge")
                .executes(ctx -> purgePreview(module, ctx.getSource(), null))
                .then(Commands.literal("confirm")
                        .executes(ctx -> purgeExecute(module, ctx.getSource(), null)))
                .then(Commands.argument("before", StringArgumentType.word())
                        .executes(ctx -> purgePreview(module, ctx.getSource(),
                                StringArgumentType.getString(ctx, "before")))
                        .then(Commands.literal("confirm")
                                .executes(ctx -> purgeExecute(module, ctx.getSource(),
                                        StringArgumentType.getString(ctx, "before")))));

        return Commands.literal("audit").then(lookup).then(rollback).then(purge);
    }

    private static int lookup(AuditModule module, CommandSourceStack source, String filter) {
        if (!ensureEnabled(module, source)) {
            return 0;
        }
        AuditQuery query;
        try {
            query = parseQuery(source, filter, module.pageSize(), module.messages());
        } catch (IllegalArgumentException ex) {
            source.sendFailure(Component.literal(ex.getMessage()));
            return 0;
        }
        CompletableFuture<List<AuditRecord>> future = module.ready()
                .thenCompose(ignored -> module.flushNow())
                .thenCompose(ignored -> module.store().query(query));
        handle(module, source, future, records -> sendLookup(module, source, query, records));
        return 1;
    }

    private static int previewRollback(AuditModule module, CommandSourceStack source, long id) {
        if (!ensureEnabled(module, source)) {
            return 0;
        }
        handle(module, source, loadData(module, id), data -> {
            if (data.isEmpty()) {
                source.sendFailure(Component.literal(module.messages().getColored("audit.record_not_found", id)));
                return;
            }
            preview(module, source, data.get());
        });
        return 1;
    }

    private static int rollback(AuditModule module, CommandSourceStack source, long id, boolean force) {
        if (!ensureEnabled(module, source)) {
            return 0;
        }
        handle(module, source, loadData(module, id), data -> {
            if (data.isEmpty()) {
                source.sendFailure(Component.literal(module.messages().getColored("audit.record_not_found", id)));
                return;
            }
            performRollback(module, source, data.get(), force);
        });
        return 1;
    }

    private static int previewBatch(AuditModule module, CommandSourceStack source, String filter) {
        if (!ensureEnabled(module, source)) {
            return 0;
        }
        BatchFilter parsed;
        try {
            parsed = parseBatchFilter(source, filter, module.batchLimit(), module.messages());
        } catch (IllegalArgumentException ex) {
            source.sendFailure(Component.literal(ex.getMessage()));
            return 0;
        }
        CompletableFuture<Long> future = module.ready()
                .thenCompose(ignored -> module.flushNow())
                .thenCompose(ignored -> module.store().countBatch(parsed.query()));
        handle(module, source, future, count -> {
            if (count <= 0) {
                source.sendSuccess(() -> Component.literal(
                        module.messages().getColored("audit.no_matching_rollback")), false);
                return;
            }
            source.sendSuccess(() -> Component.literal(module.messages().getColored(
                    "audit.batch.preview", count, parsed.limit())), false);
            if (parsed.force()) {
                source.sendSuccess(() -> Component.literal(
                        module.messages().getColored("audit.batch.force_mode")), false);
            }
            source.sendSuccess(() -> Component.literal(
                    module.messages().getColored("audit.batch.confirm_hint", filter)), false);
        });
        return 1;
    }

    private static int executeBatch(AuditModule module, CommandSourceStack source, String filter) {
        if (!ensureEnabled(module, source)) {
            return 0;
        }
        BatchFilter parsed;
        try {
            parsed = parseBatchFilter(source, filter, module.batchLimit(), module.messages());
        } catch (IllegalArgumentException ex) {
            source.sendFailure(Component.literal(ex.getMessage()));
            return 0;
        }
        CompletableFuture<List<BatchEntry>> future = module.ready()
                .thenCompose(ignored -> module.flushNow())
                .thenCompose(ignored -> loadBatchData(module, parsed.query(), parsed.limit()));
        handle(module, source, future, entries -> applyBatch(module, source, entries, parsed.force()));
        return 1;
    }

    private static CompletableFuture<List<BatchEntry>> loadBatchData(AuditModule module,
                                                                    AuditQuery query,
                                                                    int limit) {
        return module.store().queryBatch(query, limit).thenCompose(records -> {
            List<CompletableFuture<BatchEntry>> futures = new ArrayList<>(records.size());
            for (AuditRecord record : records) {
                if (!isContainerAction(record.action())) {
                    futures.add(CompletableFuture.completedFuture(new BatchEntry(record, null, null)));
                } else {
                    futures.add(module.store().loadSnapshot(record.id(), "before")
                            .thenCombine(module.store().loadSnapshot(record.id(), "after"),
                                    (before, after) -> new BatchEntry(record,
                                            before.orElse(null), after.orElse(null))));
                }
            }
            return CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new))
                    .thenApply(ignored -> futures.stream().map(CompletableFuture::join).toList());
        });
    }

    private static void applyBatch(AuditModule module,
                                   CommandSourceStack source,
                                   List<BatchEntry> entries,
                                   boolean force) {
        if (entries.isEmpty()) {
            source.sendSuccess(() -> Component.literal(
                    module.messages().getColored("audit.no_matching_rollback")), false);
            return;
        }
        int success = 0;
        int conflicts = 0;
        int failed = 0;
        List<AuditEntry> rollbacks = new ArrayList<>();
        List<Long> successIds = new ArrayList<>();

        for (BatchEntry entry : entries) {
            AuditRecord record = entry.record();
            if (isContainerAction(record.action())) {
                if (entry.before() == null || entry.after() == null) {
                    failed++;
                    continue;
                }
                ServerLevel level = resolveLevel(source, record.world());
                Container container = level == null ? null : containerAt(level, record, true);
                if (container == null) {
                    failed++;
                    continue;
                }
                if (!AuditFormat.matches(container, entry.after(), level.registryAccess()) && !force) {
                    conflicts++;
                    continue;
                }
                if (!AuditFormat.restore(container, entry.before(), level.registryAccess())) {
                    failed++;
                    continue;
                }
                success++;
                successIds.add(record.id());
                rollbacks.add(AuditEntry.simple(makeRollback(source, record,
                        "batch_container_rollback_of=" + record.id())));
            } else {
                BlockState state = AuditFormat.parseState(record.oldState());
                ServerLevel level = state == null ? null : resolveLevel(source, record.world());
                if (state == null || level == null) {
                    failed++;
                    continue;
                }
                BlockPos pos = new BlockPos(record.x(), record.y(), record.z());
                if (!level.setBlock(pos, state, 3)) {
                    failed++;
                    continue;
                }
                success++;
                successIds.add(record.id());
                rollbacks.add(AuditEntry.simple(makeRollback(source, record,
                        "batch_rollback_of=" + record.id())));
            }
        }

        LOG.info("batch rollback: total={} success={} conflicts={} failed={} force={}",
                entries.size(), success, conflicts, failed, force);
        final int successCount = success;
        final int conflictCount = conflicts;
        final int failedCount = failed;
        source.sendSuccess(() -> Component.literal(module.messages().getColored(
                "audit.batch.done", successCount, conflictCount, failedCount, entries.size())), true);

        if (rollbacks.isEmpty()) {
            return;
        }
        module.store().insertBatch(rollbacks)
                .thenCompose(ignored -> module.store().markRolledBack(successIds))
                .whenComplete((ignored, error) -> {
                    if (error != null) {
                        LOG.error("batch rollback write-back failed", error);
                        module.scheduler().onServer(() -> source.sendFailure(Component.literal(
                                module.messages().getColored("audit.batch.write_failed", rootMessage(error)))));
                    }
                });
    }

    private static AuditRecord makeRollback(CommandSourceStack source, AuditRecord found, String itemData) {
        return new AuditRecord(
                -1L,
                System.currentTimeMillis(),
                "rollback",
                source.getEntity() == null ? null : source.getEntity().getUUID(),
                source.getTextName(),
                found.world(),
                found.x(), found.y(), found.z(),
                found.targetId(),
                null,
                null,
                itemData,
                source.getEntity() == null ? "console" : "player",
                false,
                found.id()
        );
    }

    private static BatchFilter parseBatchFilter(CommandSourceStack source, String filter, int defaultLimit,
                                                MessageService messages) {
        if (filter == null || filter.isBlank()) {
            throw new IllegalArgumentException(messages.getColored("audit.batch.need_filter"));
        }
        String player = null;
        String action = null;
        Long since = null;
        Integer radius = null;
        Integer centerX = null;
        Integer centerZ = null;
        String world = null;
        boolean force = false;
        int limit = defaultLimit;

        String[] tokens = filter.trim().split("\\s+");
        for (int index = 0; index < tokens.length; index++) {
            String token = tokens[index];
            switch (token) {
                case "--player" -> player = value(tokens, ++index, token, messages);
                case "--action" -> action = value(tokens, ++index, token, messages);
                case "--time" -> since = AuditFormat.durationStart(value(tokens, ++index, token, messages), messages);
                case "--radius" -> radius = positiveInt(value(tokens, ++index, token, messages), token, messages);
                case "--limit" -> limit = positiveInt(value(tokens, ++index, token, messages), token, messages);
                case "--force" -> force = true;
                default -> throw new IllegalArgumentException(messages.getColored("audit.unknown_arg", token));
            }
        }
        if (player == null && action == null && since == null && radius == null) {
            throw new IllegalArgumentException(messages.getColored("audit.batch.need_filter"));
        }
        if (radius != null) {
            ServerPlayer playerSource = source.getPlayer();
            if (playerSource == null) {
                throw new IllegalArgumentException(messages.getColored("audit.radius_need_player"));
            }
            world = playerSource.serverLevel().dimension().location().toString();
            centerX = playerSource.blockPosition().getX();
            centerZ = playerSource.blockPosition().getZ();
        }
        limit = Math.max(1, Math.min(1000, limit));
        AuditQuery query = new AuditQuery(player, action, since, world, centerX, centerZ, radius, 1, limit);
        return new BatchFilter(query, force, limit);
    }

    private static CompletableFuture<Optional<RollbackData>> loadData(AuditModule module, long id) {
        return module.ready()
                .thenCompose(ignored -> module.store().find(id))
                .thenCompose(record -> {
                    if (record.isEmpty()) {
                        return CompletableFuture.completedFuture(Optional.empty());
                    }
                    AuditRecord found = record.get();
                    if (!isContainerAction(found.action())) {
                        return CompletableFuture.completedFuture(Optional.of(new RollbackData(found, null, null)));
                    }
                    return module.store().loadSnapshot(id, "before")
                            .thenCombine(module.store().loadSnapshot(id, "after"),
                                    (before, after) -> new RollbackData(found, before.orElse(null), after.orElse(null)))
                            .thenApply(Optional::of);
                });
    }

    private static int purgePreview(AuditModule module, CommandSourceStack source, String beforeRaw) {
        if (!ensureEnabled(module, source)) {
            return 0;
        }
        Long cutoff = purgeCutoff(module, source, beforeRaw);
        if (cutoff == null) {
            return 0;
        }
        CompletableFuture<Long> future = module.ready()
                .thenCompose(ignored -> module.store().countOlderThan(cutoff));
        handle(module, source, future, count -> {
            if (count <= 0) {
                source.sendSuccess(() -> Component.literal(
                        module.messages().getColored("audit.purge.none")), false);
                return;
            }
            source.sendSuccess(() -> Component.literal(module.messages().getColored(
                    "audit.purge.preview", count, AuditFormat.time(cutoff))), false);
            source.sendSuccess(() -> Component.literal(module.messages().getColored(
                    "audit.purge.confirm_hint", beforeRaw == null ? "" : beforeRaw + " ")), false);
        });
        return 1;
    }

    private static int purgeExecute(AuditModule module, CommandSourceStack source, String beforeRaw) {
        if (!ensureEnabled(module, source)) {
            return 0;
        }
        Long cutoff = purgeCutoff(module, source, beforeRaw);
        if (cutoff == null) {
            return 0;
        }
        CompletableFuture<Long> future = module.ready()
                .thenCompose(ignored -> module.store().countOlderThan(cutoff))
                .thenCompose(count -> {
                    if (count <= 0) {
                        return CompletableFuture.completedFuture(0L);
                    }
                    return module.store().deleteOlderThan(cutoff, 5000).thenCompose(deleted -> {
                        AuditRecord record = new AuditRecord(
                                -1L,
                                System.currentTimeMillis(),
                                "purge",
                                source.getEntity() == null ? null : source.getEntity().getUUID(),
                                source.getTextName(),
                                "minecraft:overworld",
                                0, 0, 0,
                                "deleted=" + deleted,
                                null,
                                null,
                                "cutoff=" + cutoff,
                                source.getEntity() == null ? "console" : "player",
                                false,
                                null
                        );
                        return module.store().insertBatch(List.of(AuditEntry.simple(record)))
                                .thenApply(ignored -> deleted);
                    });
                });
        handle(module, source, future, deleted -> {
            if (deleted <= 0) {
                source.sendSuccess(() -> Component.literal(
                        module.messages().getColored("audit.purge.none")), false);
            } else {
                source.sendSuccess(() -> Component.literal(
                        module.messages().getColored("audit.purge.deleted", deleted)), true);
            }
        });
        return 1;
    }

    private static Long purgeCutoff(AuditModule module, CommandSourceStack source, String beforeRaw) {
        if (beforeRaw != null) {
            try {
                return AuditFormat.durationStart(beforeRaw, module.messages());
            } catch (IllegalArgumentException ex) {
                source.sendFailure(Component.literal(ex.getMessage()));
                return null;
            }
        }
        int days = module.retentionDays();
        if (days <= 0) {
            source.sendFailure(Component.literal(module.messages().getColored("audit.purge.disabled")));
            return null;
        }
        return System.currentTimeMillis() - days * 86_400_000L;
    }

    private static void preview(AuditModule module, CommandSourceStack source, RollbackData data) {
        AuditRecord record = data.record();
        MessageService messages = module.messages();
        String problem = rollbackProblem(module, record);
        if (problem != null) {
            source.sendFailure(Component.literal(problem));
            return;
        }

        if (isContainerAction(record.action())) {
            if (data.before() == null || data.after() == null) {
                source.sendFailure(Component.literal(messages.getColored("audit.snapshot_missing")));
                return;
            }
            ServerLevel level = resolveLevel(source, record.world());
            Container container = level == null ? null : containerAt(level, record, true);
            if (container == null) {
                source.sendFailure(Component.literal(messages.getColored("audit.container_missing")));
                return;
            }
            boolean matches = AuditFormat.matches(container, data.after(), level.registryAccess());
            source.sendSuccess(() -> Component.literal(messages.getColored("audit.preview.container", line(record))), false);
            source.sendSuccess(() -> Component.literal(messages.getColored(matches
                    ? "audit.preview.container_match" : "audit.preview.container_mismatch")), false);
            source.sendSuccess(() -> Component.literal(
                    messages.getColored("audit.preview.container_warning")), false);
            source.sendSuccess(() -> Component.literal(messages.getColored(
                    "audit.preview.container_confirm", record.id(), matches ? "" : " force")), false);
            return;
        }

        source.sendSuccess(() -> Component.literal(
                messages.getColored("audit.preview.block", line(record))), false);
        source.sendSuccess(() -> Component.literal(
                messages.getColored("audit.preview.block_confirm", record.id())), false);
    }

    private static void performRollback(AuditModule module, CommandSourceStack source, RollbackData data, boolean force) {
        if (isContainerAction(data.record().action())) {
            performContainerRollback(module, source, data, force);
        } else {
            performBlockRollback(module, source, data.record());
        }
    }

    private static void performBlockRollback(AuditModule module, CommandSourceStack source, AuditRecord found) {
        String problem = rollbackProblem(module, found);
        if (problem != null) {
            source.sendFailure(Component.literal(problem));
            return;
        }
        BlockState state = AuditFormat.parseState(found.oldState());
        if (state == null) {
            LOG.warn("rollback #{} failed: cannot parse state {}", found.id(), found.oldState());
            source.sendFailure(Component.literal(module.messages().getColored("audit.parse_state_failed")));
            return;
        }
        ServerLevel level = resolveLevel(source, found.world());
        if (level == null) {
            source.sendFailure(Component.literal(
                    module.messages().getColored("audit.world_not_loaded", found.world())));
            return;
        }
        BlockPos pos = new BlockPos(found.x(), found.y(), found.z());
        if (!level.setBlock(pos, state, 3)) {
            source.sendFailure(Component.literal(module.messages().getColored("audit.block_write_failed")));
            return;
        }
        LOG.info("rollback #{} restored {} at {} {} {} {}",
                found.id(), found.targetId(), found.world(), found.x(), found.y(), found.z());
        source.sendSuccess(() -> Component.literal(
                module.messages().getColored("audit.rollback.block_done", found.id())), true);

        AuditRecord rollback = new AuditRecord(
                -1L,
                System.currentTimeMillis(),
                "rollback",
                source.getEntity() == null ? null : source.getEntity().getUUID(),
                source.getTextName(),
                found.world(),
                found.x(), found.y(), found.z(),
                found.targetId(),
                AuditFormat.state(level.getBlockState(pos)),
                found.oldState(),
                "rollback_of=" + found.id(),
                source.getEntity() == null ? "console" : "player",
                false,
                found.id()
        );
        writeRollback(module, source, rollback, found.id());
    }

    private static void performContainerRollback(AuditModule module, CommandSourceStack source, RollbackData data, boolean force) {
        AuditRecord found = data.record();
        String problem = rollbackProblem(module, found);
        if (problem != null) {
            source.sendFailure(Component.literal(problem));
            return;
        }
        if (data.before() == null || data.after() == null) {
            source.sendFailure(Component.literal(module.messages().getColored("audit.snapshot_missing")));
            return;
        }
        ServerLevel level = resolveLevel(source, found.world());
        Container container = level == null ? null : containerAt(level, found, true);
        if (container == null) {
            source.sendFailure(Component.literal(module.messages().getColored("audit.container_missing")));
            return;
        }
        if (!AuditFormat.matches(container, data.after(), level.registryAccess()) && !force) {
            source.sendFailure(Component.literal(
                    module.messages().getColored("audit.container_mismatch_confirm", found.id())));
            return;
        }
        if (!AuditFormat.restore(container, data.before(), level.registryAccess())) {
            source.sendFailure(Component.literal(module.messages().getColored("audit.container_size_mismatch")));
            return;
        }
        LOG.info("container rollback #{} restored {} at {} {} {} {} force={}",
                found.id(), found.targetId(), found.world(), found.x(), found.y(), found.z(), force);
        source.sendSuccess(() -> Component.literal(
                module.messages().getColored("audit.rollback.container_done", found.id())), true);

        AuditRecord rollback = new AuditRecord(
                -1L,
                System.currentTimeMillis(),
                "rollback",
                source.getEntity() == null ? null : source.getEntity().getUUID(),
                source.getTextName(),
                found.world(),
                found.x(), found.y(), found.z(),
                found.targetId(),
                null,
                null,
                "container_rollback_of=" + found.id(),
                source.getEntity() == null ? "console" : "player",
                false,
                found.id()
        );
        writeRollback(module, source, rollback, found.id());
    }

    private static void writeRollback(AuditModule module, CommandSourceStack source, AuditRecord rollback, long originalId) {
        module.store().insertBatch(List.of(AuditEntry.simple(rollback)))
                .thenCompose(ignored -> module.store().markRolledBack(originalId))
                .whenComplete((ignored, error) -> {
                    if (error != null) {
                        LOG.error("rollback #{} write-back failed", originalId, error);
                        module.scheduler().onServer(() -> source.sendFailure(Component.literal(
                                module.messages().getColored("audit.rollback.write_failed", rootMessage(error)))));
                    }
                });
    }

    private static Container containerAt(ServerLevel level, AuditRecord record, boolean loadChunk) {
        BlockPos pos = new BlockPos(record.x(), record.y(), record.z());
        if (loadChunk) {
            level.getChunkAt(pos);
        }
        return level.getBlockEntity(pos) instanceof Container container ? container : null;
    }

    private static boolean isContainerAction(String action) {
        return action != null && action.startsWith("container_");
    }

    private static <T> void handle(AuditModule module,
                                   CommandSourceStack source,
                                   CompletableFuture<T> future,
                                   Consumer<T> success) {
        if (!(source.getEntity() instanceof ServerPlayer)) {
            // Console / RCON: their feedback channel closes when the command returns, so finish synchronously.
            try {
                success.accept(future.join());
            } catch (CompletionException ex) {
                source.sendFailure(Component.literal(
                        module.messages().getColored("audit.operation_failed", rootMessage(ex))));
            }
            return;
        }
        future.whenComplete((value, error) -> module.scheduler().onServer(() -> {
            if (error != null) {
                source.sendFailure(Component.literal(
                    module.messages().getColored("audit.operation_failed", rootMessage(error))));
            } else {
                success.accept(value);
            }
        }));
    }

    private static void sendLookup(AuditModule module, CommandSourceStack source, AuditQuery query,
                                   List<AuditRecord> records) {
        if (records.isEmpty()) {
            source.sendSuccess(() -> Component.literal(
                    module.messages().getColored("audit.no_records")), false);
            return;
        }
        LOG.info("lookup returned {} records (player={}, action={})",
                records.size(), query.playerName(), query.action());
        for (AuditRecord record : records) {
            String line = line(record);
            source.sendSuccess(() -> Component.literal(line), false);
        }
    }

    private static boolean ensureEnabled(AuditModule module, CommandSourceStack source) {
        if (!module.isEnabled()) {
            source.sendFailure(Component.literal(
                module.messages().getColored("common.module_unavailable", "audit")));
            return false;
        }
        return true;
    }

    private static String rootMessage(Throwable error) {
        Throwable current = error;
        while (current.getCause() != null) {
            current = current.getCause();
        }
        return current.getMessage() == null ? current.getClass().getSimpleName() : current.getMessage();
    }

    private static String rollbackProblem(AuditModule module, AuditRecord record) {
        if (record.rolledBack()) {
            return module.messages().getColored("audit.already_rolled_back", record.id());
        }
        if ("block_break".equals(record.action()) || "block_place".equals(record.action())) {
            return null;
        }
        if (isContainerAction(record.action())) {
            return null;
        }
        return module.messages().getColored("audit.unsupported_rollback");
    }

    private static ServerLevel resolveLevel(CommandSourceStack source, String world) {
        try {
            ResourceLocation location = ResourceLocation.parse(world);
            return source.getServer().getLevel(ResourceKey.create(Registries.DIMENSION, location));
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private static AuditQuery parseQuery(CommandSourceStack source, String filter, int pageSize,
                                         MessageService messages) {
        String player = null;
        String action = null;
        Long since = null;
        Integer radius = null;
        Integer centerX = null;
        Integer centerZ = null;
        String world = null;
        int page = 1;

        if (!filter.isBlank()) {
            String[] tokens = filter.trim().split("\\s+");
            for (int index = 0; index < tokens.length; index++) {
                String token = tokens[index];
                switch (token) {
                    case "--player" -> player = value(tokens, ++index, token, messages);
                    case "--action" -> action = value(tokens, ++index, token, messages);
                    case "--time" -> since = AuditFormat.durationStart(value(tokens, ++index, token, messages), messages);
                    case "--radius" -> radius = positiveInt(value(tokens, ++index, token, messages), token, messages);
                    case "--page" -> page = positiveInt(value(tokens, ++index, token, messages), token, messages);
                    default -> throw new IllegalArgumentException(messages.getColored("audit.unknown_arg", token));
                }
            }
        }

        if (radius != null) {
            ServerPlayer playerSource = source.getPlayer();
            if (playerSource == null) {
                throw new IllegalArgumentException(messages.getColored("audit.radius_need_player"));
            }
            world = playerSource.serverLevel().dimension().location().toString();
            centerX = playerSource.blockPosition().getX();
            centerZ = playerSource.blockPosition().getZ();
        }

        return new AuditQuery(player, action, since, world, centerX, centerZ, radius, page, pageSize);
    }

    private static String value(String[] tokens, int index, String flag, MessageService messages) {
        if (index >= tokens.length) {
            throw new IllegalArgumentException(messages.getColored("audit.arg_missing", flag));
        }
        return tokens[index];
    }

    private static int positiveInt(String raw, String flag, MessageService messages) {
        try {
            int value = Integer.parseInt(raw);
            if (value <= 0) {
                throw new NumberFormatException("not positive");
            }
            return value;
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(messages.getColored("audit.arg_positive", flag));
        }
    }

    private static String line(AuditRecord record) {
        StringBuilder line = new StringBuilder("#").append(record.id()).append(" ")
                .append(AuditFormat.time(record.timestamp())).append(" ")
                .append(record.action());
        if (record.playerName() != null) {
            line.append(" ").append(record.playerName());
        }
        line.append(" @ ").append(record.world()).append(" ")
                .append(record.x()).append(",").append(record.y()).append(",").append(record.z());
        if (record.targetId() != null) {
            line.append(" ").append(record.targetId());
        }
        if (record.rolledBack()) {
            line.append(" [rolled_back]");
        }
        return line.toString();
    }

    private record RollbackData(AuditRecord record, ContainerSnapshot before, ContainerSnapshot after) {
    }

    private record BatchEntry(AuditRecord record, ContainerSnapshot before, ContainerSnapshot after) {
    }

    private record BatchFilter(AuditQuery query, boolean force, int limit) {
    }
}