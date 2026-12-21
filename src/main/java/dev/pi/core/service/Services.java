package dev.pi.core.service;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.pi.api.PiLogger;
import dev.pi.api.claim.ClaimProvider;
import dev.pi.api.claim.ClaimProviderRegistry;
import dev.pi.api.command.CommandRegistrar;
import dev.pi.api.economy.EconomyService;
import dev.pi.api.economy.EconomyServiceRegistry;
import dev.pi.api.event.EventRegistrar;
import dev.pi.api.integration.IntegrationRegistry;
import dev.pi.api.menu.MenuItemService;
import dev.pi.api.menu.MenuItemServiceRegistry;
import dev.pi.api.message.MessageService;
import dev.pi.api.module.ModuleConfig;
import dev.pi.api.permission.PermissionService;
import dev.pi.api.placeholder.PlaceholderService;
import dev.pi.api.schedule.Scheduler;
import dev.pi.api.storage.Storage;
import dev.pi.core.message.MessageServiceImpl;
import dev.pi.core.permission.ExternalPermissionBridge;
import dev.pi.core.permission.PermissionSettings;
import dev.pi.core.placeholders.WorldNames;
import dev.pi.core.storage.SqliteStorage;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class Services {

    private final PermissionsImpl permissionsImpl = new PermissionsImpl();
    private final MessageServiceImpl messagesImpl = new MessageServiceImpl(
            FMLPaths.CONFIGDIR.get().resolve("pi").resolve("lang"));
    private final PlaceholdersImpl placeholdersImpl = new PlaceholdersImpl(messagesImpl);
    private final SchedulerImpl schedulerImpl = new SchedulerImpl();
    private final CommandsImpl commandsImpl = new CommandsImpl();
    private final EventsImpl eventsImpl = new EventsImpl();
    private final SqliteStorage storageImpl = new SqliteStorage();
    private final EconomyImpl economyImpl = new EconomyImpl(messagesImpl);
    private final ClaimsImpl claimsImpl = new ClaimsImpl();
    private final MenuItemsImpl menuItemsImpl = new MenuItemsImpl();

    public final PermissionService permissions = permissionsImpl;
    public final MessageService messages = messagesImpl;
    public final EconomyService economy = economyImpl;
    public final EconomyServiceRegistry economyRegistry = economyImpl;
    public final PlaceholderService placeholders = placeholdersImpl;
    public final ClaimProvider claims = claimsImpl;
    public final ClaimProviderRegistry claimRegistry = claimsImpl;
    public final MenuItemService menuItems = menuItemsImpl;
    public final MenuItemServiceRegistry menuItemRegistry = menuItemsImpl;
    public final Storage storage = storageImpl;
    public final Scheduler scheduler = schedulerImpl;
    public final CommandRegistrar commands = commandsImpl;
    public final EventRegistrar events = eventsImpl;
    public final IntegrationRegistry integrations = new IntegrationsImpl();

    public void bindServer(MinecraftServer server) {
        permissionsImpl.server = server;
        placeholdersImpl.server = server;
        schedulerImpl.server = server;
        storageImpl.bindServer(server);
    }

    public void configurePermissions(ModuleConfig config) {
        permissionsImpl.configure(config);
    }

    public void configureMessages(String language) {
        messagesImpl.configure(language);
    }

    public void shutdown() {
        storageImpl.shutdown();
        schedulerImpl.shutdown();
    }

    public PiLogger logger(String id) {
        return new Slf4jLogger(id);
    }

    public List<CommandRegistration> commandRegistrations() {
        return commandsImpl.registrations;
    }

    public List<SubcommandRegistration> subcommandRegistrations() {
        return commandsImpl.subcommands;
    }

    public record CommandRegistration(
            Object owner,
            LiteralArgumentBuilder<CommandSourceStack> command,
            Set<String> aliases
    ) {
    }

    public record SubcommandRegistration(
            Object owner,
            String parent,
            LiteralArgumentBuilder<CommandSourceStack> command
    ) {
    }

    private static final class Slf4jLogger implements PiLogger {

        private final Logger logger;

        Slf4jLogger(String id) {
            this.logger = LoggerFactory.getLogger("pi." + id);
        }

        @Override
        public void info(String message, Object... args) {
            logger.info(message, args);
        }

        @Override
        public void warn(String message, Object... args) {
            logger.warn(message, args);
        }

        @Override
        public void error(String message, Object... args) {
            logger.error(message, args);
        }

        @Override
        public void error(String message, Throwable throwable) {
            logger.error(message, throwable);
        }
    }

    private static final class PermissionsImpl implements PermissionService {

        private static final Logger LOG = LoggerFactory.getLogger("pi.permissions");

        private volatile MinecraftServer server;
        private volatile PermissionSettings settings = PermissionSettings.defaults();
        private volatile ExternalPermissionBridge external;
        private volatile boolean configured;

        void configure(ModuleConfig config) {
            PermissionSettings parsed = PermissionSettings.from(config);
            this.settings = parsed;
            ExternalPermissionBridge bridge = null;
            if (!"vanilla".equals(parsed.provider())) {
                if (ModList.get().isLoaded("luckperms")) {
                    bridge = loadLuckPerms();
                } else if ("luckperms".equals(parsed.provider())) {
                    LOG.warn("permission provider 'luckperms' requested but mod is not loaded; using builtin groups");
                }
            }
            this.external = bridge;
            this.configured = true;
            if (bridge != null) {
                LOG.info("permissions provider: luckperms {}",
                        bridge.version().isBlank() ? "(unknown version)" : bridge.version());
            } else {
                LOG.info("permissions provider: vanilla (builtin groups={})", parsed.groups().size());
            }
        }

        private ExternalPermissionBridge loadLuckPerms() {
            try {
                Class<?> type = Class.forName("dev.pi.integration.luckperms.LuckPermsAdapter");
                Object instance = type.getDeclaredConstructor().newInstance();
                if (instance instanceof ExternalPermissionBridge bridge && bridge.available()) {
                    return bridge;
                }
            } catch (Throwable ex) {
                LOG.warn("LuckPerms adapter unavailable, falling back to builtin groups: {}", ex.toString());
            }
            return null;
        }

        private void ensureConfigured() {
            if (!configured) {
                configured = true;
                LOG.info("permissions provider: vanilla (builtin groups={})", settings.groups().size());
            }
        }

        @Override
        public boolean isAvailable() {
            return true;
        }

        @Override
        public String providerId() {
            ExternalPermissionBridge bridge = external;
            return bridge != null && bridge.available() ? bridge.providerId() : "vanilla";
        }

        @Override
        public boolean has(UUID player, String node) {
            ensureConfigured();
            ServerPlayer online = online(player);
            return online != null && hasDirect(online, node);
        }

        private boolean hasDirect(ServerPlayer player, String node) {
            ExternalPermissionBridge bridge = external;
            if (bridge != null && bridge.available()) {
                Boolean decision = bridge.has(player, node);
                if (decision != null) {
                    return decision;
                }
            }
            return player.hasPermissions(2);
        }

        @Override
        public String prefix(UUID player) {
            ensureConfigured();
            ServerPlayer online = online(player);
            if (online == null) {
                return "";
            }
            PermissionSettings current = settings;
            ExternalPermissionBridge bridge = external;
            if (bridge != null && bridge.available()) {
                String value = bridge.prefix(online);
                if (value != null && !value.isEmpty()) {
                    return value;
                }
                if (!current.fallbackBuiltin()) {
                    return value == null ? "" : value;
                }
            }
            return builtinValue(online, current, true);
        }

        @Override
        public String suffix(UUID player) {
            ensureConfigured();
            ServerPlayer online = online(player);
            if (online == null) {
                return "";
            }
            PermissionSettings current = settings;
            ExternalPermissionBridge bridge = external;
            if (bridge != null && bridge.available()) {
                String value = bridge.suffix(online);
                if (value != null && !value.isEmpty()) {
                    return value;
                }
                if (!current.fallbackBuiltin()) {
                    return value == null ? "" : value;
                }
            }
            return builtinValue(online, current, false);
        }

        private String builtinValue(ServerPlayer player, PermissionSettings current, boolean prefix) {
            return current.match(opLevel(player.getUUID()), node -> hasDirect(player, node))
                    .map(group -> prefix ? group.prefix() : group.suffix())
                    .orElse("");
        }

        @Override
        public int opLevel(UUID player) {
            ServerPlayer online = online(player);
            return online != null && online.hasPermissions(2) ? 2 : 0;
        }

        private ServerPlayer online(UUID player) {
            MinecraftServer current = server;
            return current == null ? null : current.getPlayerList().getPlayer(player);
        }
    }

    private static final class EconomyImpl implements EconomyService, EconomyServiceRegistry {

        private final MessageService messages;
        private volatile EconomyService delegate;

        private EconomyImpl(MessageService messages) {
            this.messages = messages;
        }

        @Override
        public void install(EconomyService service) {
            delegate = service;
        }

        @Override
        public void uninstall(EconomyService service) {
            if (delegate == service) {
                delegate = null;
            }
        }

        @Override
        public boolean isAvailable() {
            EconomyService current = delegate;
            return current != null && current.isAvailable();
        }

        @Override
        public String providerId() {
            EconomyService current = delegate;
            return current == null ? "virtual" : current.providerId();
        }

        @Override
        public CurrencyInfo currency() {
            EconomyService current = delegate;
            return current == null
                    ? new CurrencyInfo("virtual", messages.get("defaults.currency.name"), "G", 2)
                    : current.currency();
        }

        @Override
        public long balance(UUID account) {
            EconomyService current = delegate;
            return current == null ? 0 : current.balance(account);
        }

        @Override
        public EconomyResult withdraw(UUID account, long amount, String reason, String reference) {
            EconomyService current = delegate;
            return current == null ? unavailable() : current.withdraw(account, amount, reason, reference);
        }

        @Override
        public EconomyResult deposit(UUID account, long amount, String reason, String reference) {
            EconomyService current = delegate;
            return current == null ? unavailable() : current.deposit(account, amount, reason, reference);
        }

        @Override
        public EconomyResult transfer(UUID from, UUID to, long amount, String reason, String reference) {
            EconomyService current = delegate;
            return current == null ? unavailable() : current.transfer(from, to, amount, reason, reference);
        }

        @Override
        public List<BalanceEntry> top(int limit) {
            EconomyService current = delegate;
            return current == null ? List.of() : current.top(limit);
        }

        private EconomyResult unavailable() {
            return new EconomyResult(Status.UNAVAILABLE, 0, "economy module not active");
        }
    }

    private static final class PlaceholdersImpl implements PlaceholderService {

        private static final Pattern PATTERN = Pattern.compile("%([a-z0-9]+)_([a-z0-9_]+)%");
        private static final List<String> BUILTIN_KEYS = List.of(
                "pi:player_name", "pi:player_uuid", "pi:player_world", "pi:player_world_name",
                "pi:player_x", "pi:player_y", "pi:player_z",
                "pi:server_online", "pi:server_max"
        );

        private final MessageService messageService;
        private final Map<String, Registration> registrations = new HashMap<>();
        private final Map<String, CachedValue> cache = new ConcurrentHashMap<>();
        private volatile PlaceholderSettings settings = new PlaceholderSettings(1, 8, 256, "");
        private MinecraftServer server;

        private PlaceholdersImpl(MessageService messageService) {
            this.messageService = messageService;
        }

        private record Registration(String namespace, String key, PlaceholderProvider provider, Object owner) {
        }

        private record CachedValue(int tick, String value) {
        }

        @Override
        public boolean isAvailable() {
            return true;
        }

        @Override
        public void configure(PlaceholderSettings settings) {
            this.settings = settings;
            cache.clear();
        }

        @Override
        public Collection<String> keys() {
            Set<String> keys = new LinkedHashSet<>(BUILTIN_KEYS);
            keys.addAll(registrations.keySet());
            return List.copyOf(keys);
        }

        @Override
        public String resolve(String template, PlaceholderContext context) {
            if (template == null || template.isEmpty()) {
                return "";
            }
            int tick = currentTick();
            String cacheKey = (context.player() == null ? "" : context.player())
                    + "|" + (context.world() == null ? "" : context.world())
                    + "|" + (context.pos() == null ? "" : context.pos())
                    + "|" + template;
            if (settings.cacheTicks() > 0) {
                CachedValue cached = cache.get(cacheKey);
                if (cached != null && tick - cached.tick() < settings.cacheTicks()) {
                    return cached.value();
                }
            }

            String value = template;
            for (int depth = 0; depth <= settings.maxRecursion(); depth++) {
                String next = resolveOnce(value, context);
                if (next.equals(value) || !PATTERN.matcher(next).find()) {
                    value = next;
                    break;
                }
                value = next;
            }
            value = cap(value, settings.maxLength());
            if (settings.cacheTicks() > 0) {
                if (cache.size() > 4096) {
                    cache.clear();
                }
                cache.put(cacheKey, new CachedValue(tick, value));
            }
            return value;
        }

        private String resolveOnce(String template, PlaceholderContext context) {
            Matcher matcher = PATTERN.matcher(template);
            StringBuilder out = new StringBuilder();
            while (matcher.find()) {
                String namespace = matcher.group(1);
                String key = matcher.group(2);
                String value;
                Registration registration = registrations.get(namespace + ":" + key);
                if (registration != null) {
                    try {
                        value = registration.provider().resolve(context);
                    } catch (RuntimeException ex) {
                        value = settings.unknown();
                    }
                } else {
                    value = builtin(namespace, key, context);
                }
                if (value == null) {
                    value = settings.unknown();
                }
                matcher.appendReplacement(out, Matcher.quoteReplacement(value));
            }
            matcher.appendTail(out);
            return out.toString();
        }

        private int currentTick() {
            return server == null ? (int) (System.currentTimeMillis() / 50L) : server.getTickCount();
        }

        private String cap(String value, int maxLength) {
            return value.length() <= maxLength ? value : value.substring(0, maxLength);
        }

        @Override
        public void register(String namespace, String key, PlaceholderProvider provider, Object owner) {
            registrations.put(namespace + ":" + key, new Registration(namespace, key, provider, owner));
        }

        @Override
        public void unregisterAll(Object owner) {
            registrations.entrySet().removeIf(entry -> entry.getValue().owner() == owner);
            cache.clear();
        }

        private String builtin(String namespace, String key, PlaceholderContext context) {
            if (!"pi".equals(namespace)) {
                return settings.unknown();
            }
            ServerPlayer player = context.player() != null && server != null
                    ? server.getPlayerList().getPlayer(context.player())
                    : null;
            return switch (key) {
                case "player_name" -> player != null ? player.getGameProfile().getName() : settings.unknown();
                case "player_uuid" -> context.player() != null ? context.player().toString() : settings.unknown();
                case "player_world" -> player != null
                        ? player.level().dimension().location().toString()
                        : (context.world() == null ? settings.unknown() : context.world());
                case "player_world_name" -> {
                    String world = player != null
                            ? player.level().dimension().location().toString()
                            : context.world();
                    yield world == null ? settings.unknown()
                            : WorldNames.displayName(world, settings.worldNames(), messageService);
                }
                case "player_x" -> player != null ? String.valueOf(player.blockPosition().getX()) : settings.unknown();
                case "player_y" -> player != null ? String.valueOf(player.blockPosition().getY()) : settings.unknown();
                case "player_z" -> player != null ? String.valueOf(player.blockPosition().getZ()) : settings.unknown();
                case "server_online" -> server != null ? String.valueOf(server.getPlayerCount()) : settings.unknown();
                case "server_max" -> server != null ? String.valueOf(server.getMaxPlayers()) : settings.unknown();
                default -> settings.unknown();
            };
        }
    }

    private static final class ClaimsImpl implements ClaimProvider, ClaimProviderRegistry {

        private volatile ClaimProvider delegate;

        @Override
        public void install(ClaimProvider provider) {
            delegate = provider;
        }

        @Override
        public void uninstall(ClaimProvider provider) {
            if (delegate == provider) {
                delegate = null;
            }
        }

        @Override
        public boolean isAvailable() {
            ClaimProvider current = delegate;
            return current != null && current.isAvailable();
        }

        @Override
        public String providerId() {
            ClaimProvider current = delegate;
            return current == null ? "internal" : current.providerId();
        }

        @Override
        public Optional<ClaimInfo> claimAt(String world, int chunkX, int chunkZ) {
            ClaimProvider current = delegate;
            return current == null ? Optional.empty() : current.claimAt(world, chunkX, chunkZ);
        }

        @Override
        public boolean isAllowed(UUID player, ClaimAction action, String world, net.minecraft.core.BlockPos pos) {
            ClaimProvider current = delegate;
            return current == null || current.isAllowed(player, action, world, pos);
        }

        @Override
        public int count(UUID player) {
            ClaimProvider current = delegate;
            return current == null ? 0 : current.count(player);
        }

        @Override
        public List<ClaimCount> top(int limit) {
            ClaimProvider current = delegate;
            return current == null ? List.of() : current.top(limit);
        }
    }

    private static final class MenuItemsImpl implements MenuItemService, MenuItemServiceRegistry {

        private volatile MenuItemService delegate;

        @Override
        public void install(MenuItemService service) {
            delegate = service;
        }

        @Override
        public void uninstall(MenuItemService service) {
            if (delegate == service) {
                delegate = null;
            }
        }

        @Override
        public boolean isAvailable() {
            MenuItemService current = delegate;
            return current != null && current.isAvailable();
        }

        @Override
        public ItemStack createMenuStack(ServerPlayer player) {
            MenuItemService current = delegate;
            return current == null ? ItemStack.EMPTY : current.createMenuStack(player);
        }
    }

    private static final class SchedulerImpl implements Scheduler {

        private static final org.slf4j.Logger LOG = LoggerFactory.getLogger("pi.scheduler");

        private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "pi-scheduler");
            thread.setDaemon(true);
            return thread;
        });
        private final Map<Object, Set<ScheduledFuture<?>>> ownerTasks = new ConcurrentHashMap<>();

        private MinecraftServer server;

        @Override
        public void onServer(Runnable task) {
            if (server != null) {
                server.execute(task);
            } else {
                task.run();
            }
        }

        @Override
        public void onServerLater(Object owner, int delayTicks, Runnable task) {
            if (owner == null) {
                throw new IllegalArgumentException("owner is required");
            }
            long delayMs = Math.max(0, delayTicks) * 50L;
            ScheduledFuture<?>[] holder = new ScheduledFuture<?>[1];
            synchronized (ownerTasks) {
                holder[0] = executor.schedule(() -> {
                    unregister(owner, holder[0]);
                    onServer(() -> runGuarded(task));
                }, delayMs, TimeUnit.MILLISECONDS);
                register(owner, holder[0]);
            }
        }

        @Override
        public RepeatingTask repeatOnServer(Object owner, int intervalTicks, Runnable task) {
            if (owner == null) {
                throw new IllegalArgumentException("owner is required");
            }
            long period = Math.max(1, intervalTicks) * 50L;
            ScheduledFuture<?> future = executor.scheduleAtFixedRate(
                    () -> onServer(() -> runGuarded(task)), period, period, TimeUnit.MILLISECONDS);
            register(owner, future);
            return new RepeatingTask() {
                @Override
                public void cancel() {
                    future.cancel(false);
                    unregister(owner, future);
                }

                @Override
                public boolean isRunning() {
                    return !future.isCancelled() && !future.isDone();
                }
            };
        }

        @Override
        public CompletableFuture<Void> async(Runnable task) {
            return CompletableFuture.runAsync(task, executor);
        }

        @Override
        public void cancelAll(Object owner) {
            if (owner == null) {
                return;
            }
            Set<ScheduledFuture<?>> tasks = ownerTasks.remove(owner);
            if (tasks != null) {
                for (ScheduledFuture<?> future : tasks) {
                    future.cancel(false);
                }
            }
        }

        private void register(Object owner, ScheduledFuture<?> future) {
            synchronized (ownerTasks) {
                ownerTasks.computeIfAbsent(owner, key -> ConcurrentHashMap.newKeySet()).add(future);
            }
        }

        private void unregister(Object owner, ScheduledFuture<?> future) {
            if (future == null) {
                return;
            }
            synchronized (ownerTasks) {
                Set<ScheduledFuture<?>> tasks = ownerTasks.get(owner);
                if (tasks != null) {
                    tasks.remove(future);
                    if (tasks.isEmpty()) {
                        ownerTasks.remove(owner);
                    }
                }
            }
        }

        private static void runGuarded(Runnable task) {
            try {
                task.run();
            } catch (Throwable ex) {
                LOG.error("scheduled task failed", ex);
            }
        }

        void shutdown() {
            executor.shutdown();
            try {
                executor.awaitTermination(5, TimeUnit.SECONDS);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private static final class CommandsImpl implements CommandRegistrar {

        private final List<CommandRegistration> registrations = new ArrayList<>();
        private final List<SubcommandRegistration> subcommands = new ArrayList<>();

        @Override
        public void register(Object owner, LiteralArgumentBuilder<CommandSourceStack> command, Set<String> aliases) {
            registrations.add(new CommandRegistration(owner, command, Set.copyOf(aliases)));
        }

        @Override
        public void registerSubcommand(Object owner, String parent, LiteralArgumentBuilder<CommandSourceStack> subcommand) {
            subcommands.add(new SubcommandRegistration(owner, parent, subcommand));
        }
    }

    private static final class EventsImpl implements EventRegistrar {

        private final Map<Object, List<Object>> listeners = new HashMap<>();

        @Override
        public void register(Object owner, Object listener) {
            NeoForge.EVENT_BUS.register(listener);
            listeners.computeIfAbsent(owner, key -> new ArrayList<>()).add(listener);
        }

        @Override
        public void unregisterAll(Object owner) {
            List<Object> owned = listeners.remove(owner);
            if (owned != null) {
                owned.forEach(NeoForge.EVENT_BUS::unregister);
            }
        }
    }

    private static final class IntegrationsImpl implements IntegrationRegistry {

        @Override
        public boolean isLoaded(String modId) {
            return ModList.get().isLoaded(modId);
        }

        @Override
        public String version(String modId) {
            return ModList.get().getModContainerById(modId)
                    .map(container -> container.getModInfo().getVersion().toString())
                    .orElse("");
        }

        @Override
        public <T> Optional<T> adapter(Class<T> type) {
            return Optional.empty();
        }
    }
}