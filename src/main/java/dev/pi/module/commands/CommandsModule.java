package dev.pi.module.commands;

import dev.pi.api.module.ModuleContext;
import dev.pi.api.module.PiModule;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

public final class CommandsModule implements PiModule {

    private volatile ModuleContext ctx;
    private volatile CommandsSettings settings;
    private volatile CommandsStore store;
    private volatile TeleportService teleport;
    private volatile CommandsListener listener;
    private volatile CompletableFuture<Void> ready = CompletableFuture.completedFuture(null);

    private final Map<UUID, TpaRequest> tpaRequests = new ConcurrentHashMap<>();
    private final Set<UUID> tpaDisabled = ConcurrentHashMap.newKeySet();
    private final Set<UUID> afk = ConcurrentHashMap.newKeySet();

    @Override
    public String id() {
        return "commands";
    }

    public dev.pi.api.message.MessageService messages() {
        return ctx.messages();
    }

    @Override
    public void onRegister(ModuleContext ctx) {
        this.ctx = ctx;
        this.settings = CommandsSettings.from(ctx.config());
        this.store = new CommandsStore(ctx.storage().namespace("commands"), ctx.logger());
        this.teleport = new TeleportService(settings, store, ctx.scheduler(), this, ctx.messages());
        for (var command : CommandsCommands.build(this)) {
            ctx.commands().register(this, command, Set.of());
        }
    }

    @Override
    public void onEnable(ModuleContext ctx) {
        this.ctx = ctx;
        this.settings = CommandsSettings.from(ctx.config());
        this.teleport = new TeleportService(settings, store, ctx.scheduler(), this, ctx.messages());
        this.ready = store.init().exceptionally(error -> {
            ctx.logger().error("commands storage init failed", error);
            return null;
        });
        this.listener = new CommandsListener(this);
        ctx.events().register(this, listener);
        ctx.logger().info("commands enabled (homes={}, warps={}, tpa={}, rtp={})",
                settings.homesEnabled(), settings.warpsEnabled(), settings.tpaEnabled(), settings.rtpEnabled());
    }

    @Override
    public void reloadConfig(ModuleContext ctx) {
        this.settings = CommandsSettings.from(ctx.config());
        if (teleport != null) {
            teleport.cancelAll();
        }
        this.teleport = new TeleportService(settings, store, ctx.scheduler(), this, ctx.messages());
        ctx.logger().info("commands config reloaded (homes={}, warps={}, tpa={}, rtp={})",
                settings.homesEnabled(), settings.warpsEnabled(), settings.tpaEnabled(), settings.rtpEnabled());
    }

    @Override
    public void onDisable(ModuleContext ctx) {
        if (teleport != null) {
            teleport.cancelAll();
        }
        if (listener != null) {
            ctx.events().unregisterAll(this);
            listener = null;
        }
        tpaRequests.clear();
        tpaDisabled.clear();
        afk.clear();
    }

    public void requestTpa(ServerPlayer from, ServerPlayer to, boolean here) {
        if (!settings.tpaEnabled()) {
            message(from, msg("commands.tpa.disabled"));
            return;
        }
        if (tpaDisabled.contains(to.getUUID())) {
            message(from, msg("commands.tpa.target_disabled", to.getGameProfile().getName()));
            return;
        }
        tpaRequests.put(to.getUUID(), new TpaRequest(from.getUUID(), to.getUUID(),
                from.getGameProfile().getName(), here,
                System.currentTimeMillis() + settings.tpaTimeout() * 1000L));
        message(from, msg("commands.tpa.sent", to.getGameProfile().getName()));
        message(to, msg(here ? "commands.tpa.request_here" : "commands.tpa.request_there",
                from.getGameProfile().getName()));
    }

    public void acceptTpa(ServerPlayer target, String expectedFrom) {
        TpaRequest request = tpaRequests.get(target.getUUID());
        if (request == null) {
            message(target, msg("commands.tpa.none_pending"));
            return;
        }
        if (request.expiresAt() < System.currentTimeMillis()) {
            tpaRequests.remove(target.getUUID());
            message(target, msg("commands.tpa.expired"));
            return;
        }
        ServerPlayer from = target.getServer().getPlayerList().getPlayer(request.from());
        if (from == null) {
            tpaRequests.remove(target.getUUID());
            message(target, msg("commands.tpa.requester_offline"));
            return;
        }
        if (expectedFrom != null && !from.getGameProfile().getName().equalsIgnoreCase(expectedFrom)) {
            message(target, msg("commands.tpa.no_request_from", expectedFrom));
            return;
        }
        tpaRequests.remove(target.getUUID());
        ServerPlayer mover = request.here() ? target : from;
        ServerPlayer destination = request.here() ? from : target;
        if (!settings.tpaCrossWorld() && !destination.serverLevel().dimension()
                .equals(mover.serverLevel().dimension())) {
            message(target, msg("commands.tpa.cross_world_disabled"));
            message(from, msg("commands.tpa.cross_world_disabled"));
            return;
        }
        boolean started = teleport.request(mover, destination.serverLevel(),
                destination.getX(), destination.getY(), destination.getZ(),
                destination.getYRot(), destination.getXRot(),
                "tpa", settings.tpaWarmup(), settings.tpaCooldown(), true);
        if (!started) {
            message(target, msg("commands.tpa.cannot_start"));
            return;
        }
        message(target, msg("commands.tpa.accepted"));
    }

    public void denyTpa(ServerPlayer target, String expectedFrom) {
        TpaRequest request = tpaRequests.get(target.getUUID());
        if (request == null) {
            message(target, msg("commands.tpa.none_pending"));
            return;
        }
        if (expectedFrom != null) {
            ServerPlayer from = target.getServer().getPlayerList().getPlayer(request.from());
            if (from == null || !from.getGameProfile().getName().equalsIgnoreCase(expectedFrom)) {
                message(target, msg("commands.tpa.no_request_from", expectedFrom));
                return;
            }
        }
        tpaRequests.remove(target.getUUID());
        message(target, msg("commands.tpa.denied"));
        ServerPlayer from = target.getServer().getPlayerList().getPlayer(request.from());
        if (from != null) {
            message(from, msg("commands.tpa.deny_notified", target.getGameProfile().getName()));
        }
    }

    public void onPlayerLogout(UUID player) {
        afk.remove(player);
        tpaRequests.entrySet().removeIf(entry ->
                entry.getKey().equals(player) || entry.getValue().from().equals(player));
    }

    public boolean toggleTpa(ServerPlayer player) {
        UUID id = player.getUUID();
        if (tpaDisabled.remove(id)) {
            message(player, msg("commands.tpa.toggle_on"));
            return true;
        }
        tpaDisabled.add(id);
        tpaRequests.remove(id);
        message(player, msg("commands.tpa.toggle_off"));
        return false;
    }

    public boolean toggleAfk(ServerPlayer player) {
        UUID id = player.getUUID();
        if (afk.remove(id)) {
            message(player, msg("commands.afk.off"));
            return false;
        }
        afk.add(id);
        message(player, msg("commands.afk.on"));
        return true;
    }

    public boolean isAfk(UUID player) {
        return afk.contains(player);
    }

    public String pendingTpaSender(UUID target) {
        TpaRequest request = tpaRequests.get(target);
        return request == null ? null : request.fromName();
    }

    public CommandsSettings settings() {
        return settings;
    }

    public CommandsStore store() {
        return store;
    }

    public TeleportService teleport() {
        return teleport;
    }

    public CompletableFuture<Void> ready() {
        return ready;
    }

    private String msg(String key, Object... args) {
        return messages().getColored(key, args);
    }

    private static void message(ServerPlayer player, String text) {
        player.displayClientMessage(Component.literal(text), false);
    }

    private record TpaRequest(UUID from, UUID to, String fromName, boolean here, long expiresAt) {
    }
}