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

    @Override
    public void onRegister(ModuleContext ctx) {
        this.settings = CommandsSettings.from(ctx.config());
        this.store = new CommandsStore(ctx.storage().namespace("commands"), ctx.logger());
        this.teleport = new TeleportService(settings, store, ctx.scheduler(), this);
        for (var command : CommandsCommands.build(this)) {
            ctx.commands().register(this, command, Set.of());
        }
    }

    @Override
    public void onEnable(ModuleContext ctx) {
        this.settings = CommandsSettings.from(ctx.config());
        this.teleport = new TeleportService(settings, store, ctx.scheduler(), this);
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
        this.teleport = new TeleportService(settings, store, ctx.scheduler(), this);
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
            message(from, "传送请求功能已禁用");
            return;
        }
        if (tpaDisabled.contains(to.getUUID())) {
            message(from, to.getGameProfile().getName() + " 已关闭传送请求");
            return;
        }
        tpaRequests.put(to.getUUID(), new TpaRequest(from.getUUID(), to.getUUID(),
                from.getGameProfile().getName(), here,
                System.currentTimeMillis() + settings.tpaTimeout() * 1000L));
        message(from, "已向 " + to.getGameProfile().getName() + " 发送传送请求");
        message(to, from.getGameProfile().getName()
                + (here ? " 请求你传送到他/她那里" : " 请求传送到你这里")
                + "；使用 /tpaccept 或 /tpdeny");
    }

    public void acceptTpa(ServerPlayer target, String expectedFrom) {
        TpaRequest request = tpaRequests.get(target.getUUID());
        if (request == null) {
            message(target, "没有待处理的传送请求");
            return;
        }
        if (request.expiresAt() < System.currentTimeMillis()) {
            tpaRequests.remove(target.getUUID());
            message(target, "传送请求已过期");
            return;
        }
        ServerPlayer from = target.getServer().getPlayerList().getPlayer(request.from());
        if (from == null) {
            tpaRequests.remove(target.getUUID());
            message(target, "请求者已离线");
            return;
        }
        if (expectedFrom != null && !from.getGameProfile().getName().equalsIgnoreCase(expectedFrom)) {
            message(target, "没有来自 " + expectedFrom + " 的请求");
            return;
        }
        tpaRequests.remove(target.getUUID());
        ServerPlayer mover = request.here() ? target : from;
        ServerPlayer destination = request.here() ? from : target;
        if (!settings.tpaCrossWorld() && !destination.serverLevel().dimension()
                .equals(mover.serverLevel().dimension())) {
            message(target, "跨世界传送已禁用");
            message(from, "跨世界传送已禁用");
            return;
        }
        boolean started = teleport.request(mover, destination.serverLevel(),
                destination.getX(), destination.getY(), destination.getZ(),
                destination.getYRot(), destination.getXRot(),
                "tpa", settings.tpaWarmup(), settings.tpaCooldown(), true);
        if (!started) {
            message(target, "传送未能开始（可能在冷却中）");
            return;
        }
        message(target, "已接受传送请求");
    }

    public void denyTpa(ServerPlayer target, String expectedFrom) {
        TpaRequest request = tpaRequests.get(target.getUUID());
        if (request == null) {
            message(target, "没有待处理的传送请求");
            return;
        }
        if (expectedFrom != null) {
            ServerPlayer from = target.getServer().getPlayerList().getPlayer(request.from());
            if (from == null || !from.getGameProfile().getName().equalsIgnoreCase(expectedFrom)) {
                message(target, "没有来自 " + expectedFrom + " 的请求");
                return;
            }
        }
        tpaRequests.remove(target.getUUID());
        message(target, "已拒绝传送请求");
        ServerPlayer from = target.getServer().getPlayerList().getPlayer(request.from());
        if (from != null) {
            message(from, target.getGameProfile().getName() + " 拒绝了你的传送请求");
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
            message(player, "已开启传送请求");
            return true;
        }
        tpaDisabled.add(id);
        tpaRequests.remove(id);
        message(player, "已关闭传送请求");
        return false;
    }

    public boolean toggleAfk(ServerPlayer player) {
        UUID id = player.getUUID();
        if (afk.remove(id)) {
            message(player, "已取消暂离");
            return false;
        }
        afk.add(id);
        message(player, "已进入暂离");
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

    private static void message(ServerPlayer player, String text) {
        player.displayClientMessage(Component.literal(text), false);
    }

    private record TpaRequest(UUID from, UUID to, String fromName, boolean here, long expiresAt) {
    }
}