package dev.pi.core.module;

import dev.pi.api.ErrorCode;
import dev.pi.api.PiException;
import dev.pi.api.PiLogger;
import dev.pi.api.claim.ClaimProvider;
import dev.pi.api.command.CommandRegistrar;
import dev.pi.api.economy.EconomyService;
import dev.pi.api.event.EventRegistrar;
import dev.pi.api.integration.IntegrationRegistry;
import dev.pi.api.module.ModuleConfig;
import dev.pi.api.module.ModuleContext;
import dev.pi.api.module.ModuleManager;
import dev.pi.api.module.ModuleMode;
import dev.pi.api.module.ModuleState;
import dev.pi.api.module.ModuleStatus;
import dev.pi.api.module.PiModule;
import dev.pi.api.permission.PermissionService;
import dev.pi.api.placeholder.PlaceholderService;
import dev.pi.api.schedule.Scheduler;
import dev.pi.api.storage.Storage;
import dev.pi.core.config.ConfigService;
import dev.pi.core.service.Services;
import net.minecraft.server.MinecraftServer;
import net.neoforged.fml.ModList;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ModuleManagerImpl implements ModuleManager {

    private static final Logger LOG = LoggerFactory.getLogger("pi.modules");

    private final ConfigService config;
    private final Services services;
    private final LinkedHashMap<String, Entry> entries = new LinkedHashMap<>();
    private MinecraftServer server;

    public ModuleManagerImpl(ConfigService config, Services services, List<PiModule> modules) {
        this.config = config;
        this.services = services;
        modules.stream()
                .sorted(Comparator.comparingInt(PiModule::priority).thenComparing(PiModule::id))
                .forEach(module -> entries.put(module.id(), new Entry(module)));
    }

    public void registerAll() {
        for (Entry entry : entries.values()) {
            entry.mode = config.mode(entry.module.id(), ModuleMode.AUTO);
            entry.config = config.moduleConfig(entry.module.id());
            entry.context = new Context(entry);
            try {
                entry.module.onRegister(entry.context);
                boolean off = entry.mode == ModuleMode.OFF;
                set(entry, off ? ModuleState.DISABLED : ModuleState.REGISTERED, false,
                        off ? "mode=off" : null);
            } catch (Exception ex) {
                fail(entry, ex);
            }
        }
    }

    public void onServerStarted(MinecraftServer server) {
        this.server = server;
        services.bindServer(server);
        services.configureMessages(config.language());
        services.configurePermissions(config.permissionsConfig());

        for (Entry entry : entries.values()) {
            if (entry.state == ModuleState.FAILED) {
                continue;
            }
            if (entry.mode == ModuleMode.OFF) {
                disableBehavior(entry);
                set(entry, ModuleState.DISABLED, false, "mode=off");
                continue;
            }
            String missing = missingHardDependency(entry);
            if (missing != null) {
                disableBehavior(entry);
                set(entry, ModuleState.DISABLED, false, "missing hard dependency: " + missing);
                continue;
            }
            Environment environment = environment(entry.module.id());
            if (environment.standby && entry.mode != ModuleMode.ON) {
                disableBehavior(entry);
                set(entry, ModuleState.STANDBY, false, environment.reason);
                continue;
            }
            if (environment.standby) {
                LOG.warn("module {} forced ON despite {}", entry.module.id(), environment.reason);
            }
            entry.degraded = environment.degraded && entry.mode != ModuleMode.ON;
            entry.reason = entry.degraded ? environment.reason : null;
            try {
                entry.module.onServerStarting(entry.context);
                entry.module.onEnable(entry.context);
                entry.module.onServerStarted(entry.context);
                set(entry, ModuleState.ACTIVE, entry.degraded, entry.reason);
            } catch (Exception ex) {
                fail(entry, ex);
            }
        }
    }

    public void onServerStopping() {
        List<Entry> reversed = new ArrayList<>(entries.values());
        java.util.Collections.reverse(reversed);
        for (Entry entry : reversed) {
            if (entry.state == ModuleState.ACTIVE || entry.state == ModuleState.STANDBY) {
                try {
                    entry.module.onServerStopping(entry.context);
                } catch (Exception ex) {
                    LOG.error("module {} failed during onServerStopping", entry.module.id(), ex);
                }
                disableBehavior(entry);
                set(entry, ModuleState.STOPPED, false, null);
            }
        }
    }

    @Override
    public void setMode(String id, ModuleMode mode) {
        Entry entry = entries.get(id);
        if (entry == null) {
            throw new PiException(ErrorCode.NOT_FOUND, "unknown module: " + id);
        }
        entry.mode = mode;
        config.setMode(id, mode);

        if (entry.state == ModuleState.FAILED) {
            LOG.warn("module {} is FAILED; fix the error and use /pi reload", id);
            return;
        }
        if (server == null) {
            boolean off = mode == ModuleMode.OFF;
            set(entry, off ? ModuleState.DISABLED : ModuleState.REGISTERED, false,
                    off ? "mode=off" : null);
            return;
        }
        applyLive(entry);
    }

    @Override
    public void reload() {
        config.reload();
        services.configureMessages(config.language());
        services.configurePermissions(config.permissionsConfig());
        for (Entry entry : entries.values()) {
            entry.mode = config.mode(entry.module.id(), ModuleMode.AUTO);
            entry.config = config.moduleConfig(entry.module.id());
            if (entry.state == ModuleState.FAILED) {
                continue;
            }
            if (server == null) {
                boolean off = entry.mode == ModuleMode.OFF;
                set(entry, off ? ModuleState.DISABLED : ModuleState.REGISTERED, false,
                        off ? "mode=off" : null);
                continue;
            }
            applyLive(entry);
            if (entry.state == ModuleState.ACTIVE) {
                try {
                    entry.module.reloadConfig(entry.context);
                } catch (Exception ex) {
                    LOG.error("module {} failed to reload config", entry.module.id(), ex);
                }
            }
        }
    }

    @Override
    public Collection<ModuleStatus> statuses() {
        List<ModuleStatus> statuses = new ArrayList<>(entries.size());
        entries.values().forEach(entry -> statuses.add(entry.status()));
        return List.copyOf(statuses);
    }

    @Override
    public ModuleStatus status(String id) {
        Entry entry = entries.get(id);
        if (entry == null) {
            throw new PiException(ErrorCode.NOT_FOUND, "unknown module: " + id);
        }
        return entry.status();
    }

    @Override
    public boolean isActive(String id) {
        Entry entry = entries.get(id);
        return entry != null && entry.state == ModuleState.ACTIVE;
    }

    @Override
    public String reason(String id) {
        Entry entry = entries.get(id);
        return entry == null ? "unknown module" : entry.reason;
    }

    private void applyLive(Entry entry) {
        if (entry.mode == ModuleMode.OFF) {
            disableBehavior(entry);
            set(entry, ModuleState.DISABLED, false, "mode=off");
            return;
        }
        String missing = missingHardDependency(entry);
        if (missing != null) {
            disableBehavior(entry);
            set(entry, ModuleState.DISABLED, false, "missing hard dependency: " + missing);
            return;
        }
        Environment environment = environment(entry.module.id());
        if (environment.standby && entry.mode != ModuleMode.ON) {
            disableBehavior(entry);
            set(entry, ModuleState.STANDBY, false, environment.reason);
            return;
        }
        boolean wasActive = entry.state == ModuleState.ACTIVE;
        entry.degraded = environment.degraded && entry.mode != ModuleMode.ON;
        entry.reason = entry.degraded ? environment.reason : null;
        if (!wasActive) {
            try {
                entry.module.onServerStarting(entry.context);
                entry.module.onEnable(entry.context);
                entry.module.onServerStarted(entry.context);
            } catch (Exception ex) {
                fail(entry, ex);
                return;
            }
        }
        set(entry, ModuleState.ACTIVE, entry.degraded, entry.reason);
    }

    private void disableBehavior(Entry entry) {
        if (entry.state == ModuleState.ACTIVE || entry.state == ModuleState.STANDBY) {
            try {
                entry.module.onDisable(entry.context);
            } catch (Exception ex) {
                LOG.error("module {} failed during onDisable", entry.module.id(), ex);
            }
            services.events.unregisterAll(entry.module);
            services.scheduler.cancelAll(entry.module);
        }
    }

    private String missingHardDependency(Entry entry) {
        for (String dependency : entry.module.hardRequires()) {
            Entry target = entries.get(dependency);
            if (target == null) {
                return dependency + " (not installed)";
            }
            if (target.mode == ModuleMode.OFF || target.state == ModuleState.FAILED) {
                return dependency;
            }
        }
        return null;
    }

    private Environment environment(String id) {
        if ("auth".equals(id)) {
            boolean online = server != null && server.usesAuthentication();
            return online ? new Environment(true, false, "online-mode=true") : Environment.ACTIVE;
        }
        if ("chat".equals(id) && ModList.get().isLoaded("tab")) {
            return new Environment(false, true, "format=off (TAB)");
        }
        if ("economy".equals(id)) {
            String configured = config.moduleConfig("economy").getString("provider", "auto");
            if (!"virtual".equalsIgnoreCase(configured)) {
                String provider = externalEconomy();
                if (provider != null) {
                    // v1 尚未实现 LC / Impactor 适配器；检测到外部经济时让位，避免双记账。
                    return new Environment(true, false, "provider=" + provider + " (adapter pending v1)");
                }
            }
        }
        if ("claims".equals(id)) {
            String configured = config.moduleConfig("claims").getString("provider", "auto");
            if (!"internal".equalsIgnoreCase(configured)) {
                String provider = externalClaims();
                if (provider != null) {
                    // v1 尚未实现 OPAC / FTB Chunks 只读适配器；检测到外部圈地时让位，避免双重保护。
                    return new Environment(true, false, "provider=" + provider + " (adapter pending v1)");
                }
            }
        }
        if ("commands".equals(id) && ModList.get().isLoaded("ftbessentials")) {
            return new Environment(false, true, "alias conflicts: ftbessentials");
        }
        return Environment.ACTIVE;
    }

    private String externalEconomy() {
        if (ModList.get().isLoaded("impactor")) {
            return "impactor";
        }
        if (ModList.get().isLoaded("lightmanscurrency")) {
            return "lightmans";
        }
        return null;
    }

    private String externalClaims() {
        if (ModList.get().isLoaded("openpartiesandclaims")) {
            return "opac";
        }
        if (ModList.get().isLoaded("ftbchunks")) {
            return "ftb-chunks";
        }
        return null;
    }

    private void fail(Entry entry, Exception ex) {
        LOG.error("module {} failed", entry.module.id(), ex);
        try {
            entry.module.onDisable(entry.context);
        } catch (Exception cleanup) {
            LOG.error("module {} failed during cleanup", entry.module.id(), cleanup);
        }
        services.events.unregisterAll(entry.module);
        services.scheduler.cancelAll(entry.module);
        set(entry, ModuleState.FAILED, false, "error: " + ex.getMessage());
    }

    private void set(Entry entry, ModuleState state, boolean degraded, String reason) {
        entry.state = state;
        entry.degraded = degraded;
        entry.reason = reason;
        entry.lastTransitionAt = System.currentTimeMillis();
    }

    private static final class Entry {

        private final PiModule module;
        private ModuleMode mode = ModuleMode.AUTO;
        private ModuleState state = ModuleState.DISCOVERED;
        private boolean degraded;
        private String reason;
        private long lastTransitionAt = System.currentTimeMillis();
        private ModuleConfig config;
        private ModuleContext context;

        private Entry(PiModule module) {
            this.module = module;
        }

        private ModuleStatus status() {
            return new ModuleStatus(module.id(), mode, state, degraded, reason, lastTransitionAt);
        }
    }

    private final class Context implements ModuleContext {

        private final Entry entry;

        private Context(Entry entry) {
            this.entry = entry;
        }

        @Override
        public PiModule module() {
            return entry.module;
        }

        @Override
        public ModuleConfig config() {
            return entry.config;
        }

        @Override
        public PiLogger logger() {
            return services.logger(entry.module.id());
        }

        @Override
        public PermissionService permissions() {
            return services.permissions;
        }

        @Override
        public EconomyService economy() {
            return services.economy;
        }

        @Override
        public PlaceholderService placeholders() {
            return services.placeholders;
        }

        @Override
        public ClaimProvider claims() {
            return services.claims;
        }

        @Override
        public dev.pi.api.menu.MenuItemService menuItems() {
            return services.menuItems;
        }

        @Override
        public dev.pi.api.message.MessageService messages() {
            return services.messages;
        }

        @Override
        public Storage storage() {
            return services.storage;
        }

        @Override
        public Scheduler scheduler() {
            return services.scheduler;
        }

        @Override
        public CommandRegistrar commands() {
            return services.commands;
        }

        @Override
        public EventRegistrar events() {
            return services.events;
        }

        @Override
        public IntegrationRegistry integrations() {
            return services.integrations;
        }

        @Override
        public ModuleStatus status() {
            return entry.status();
        }
    }

    private record Environment(boolean standby, boolean degraded, String reason) {

        private static final Environment ACTIVE = new Environment(false, false, null);
    }
}