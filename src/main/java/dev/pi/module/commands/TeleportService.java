package dev.pi.module.commands;

import dev.pi.api.message.MessageService;
import dev.pi.api.schedule.Scheduler;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class TeleportService {

    private final CommandsSettings settings;
    private final CommandsStore store;
    private final Scheduler scheduler;
    private final Object owner;
    private final MessageService messages;
    private final Map<UUID, Pending> pending = new ConcurrentHashMap<>();
    private final Map<String, Long> cooldowns = new ConcurrentHashMap<>();

    public TeleportService(CommandsSettings settings, CommandsStore store, Scheduler scheduler, Object owner,
                           MessageService messages) {
        this.settings = settings;
        this.store = store;
        this.scheduler = scheduler;
        this.owner = owner;
        this.messages = messages;
    }

    public boolean request(ServerPlayer player,
                           ServerLevel level,
                           double x,
                           double y,
                           double z,
                           float yaw,
                           float pitch,
                           String command,
                           int warmupSeconds,
                           int cooldownSeconds,
                           boolean recordBack) {
        int remaining = cooldownRemaining(player, command);
        if (remaining > 0 && !player.hasPermissions(2)) {
            message(player, messages.getColored("commands.teleport.cooldown", CommandsUtil.formatSeconds(remaining)));
            return false;
        }
        cancel(player, null);
        if (warmupSeconds <= 0) {
            doTeleport(player, level, x, y, z, yaw, pitch, command, cooldownSeconds, recordBack);
            return true;
        }
        Pending entry = new Pending(player, level, x, y, z, yaw, pitch, command,
                player.getX(), player.getY(), player.getZ(),
                player.level().dimension().location().toString(),
                cooldownSeconds, recordBack);
        pending.put(player.getUUID(), entry);
        entry.task = scheduler.repeatOnServer(owner, 5, () -> checkStillValid(player));
        scheduler.onServerLater(owner, Math.max(1, warmupSeconds) * 20, () -> finish(player.getUUID()));
        message(player, messages.getColored("commands.teleport.warmup", CommandsUtil.formatSeconds(warmupSeconds)));
        return true;
    }

    private void finish(UUID playerId) {
        Pending entry = pending.remove(playerId);
        if (entry == null) {
            return;
        }
        if (entry.task != null) {
            entry.task.cancel();
        }
        if (entry.player.isRemoved()) {
            return;
        }
        doTeleport(entry.player, entry.level, entry.x, entry.y, entry.z, entry.yaw, entry.pitch,
                entry.command, entry.cooldownSeconds, entry.recordBack);
    }

    private void checkStillValid(ServerPlayer player) {
        Pending entry = pending.get(player.getUUID());
        if (entry == null) {
            return;
        }
        String world = player.level().dimension().location().toString();
        double dx = player.getX() - entry.startX;
        double dy = player.getY() - entry.startY;
        double dz = player.getZ() - entry.startZ;
        if (!world.equals(entry.startWorld) || dx * dx + dy * dy + dz * dz > 0.25) {
            cancel(player, messages.getColored("commands.teleport.cancel_move"));
        }
    }

    private void doTeleport(ServerPlayer player, ServerLevel level,
                            double x, double y, double z, float yaw, float pitch,
                            String command, int cooldownSeconds, boolean recordBack) {
        if (recordBack && settings.backOnTeleport()) {
            ServerLevel from = player.serverLevel();
            store.setBack(player.getUUID(), new CommandsStore.Back(
                    from.dimension().location().toString(),
                    player.getX(), player.getY(), player.getZ(),
                    player.getYRot(), player.getXRot(), command));
        }
        player.teleportTo(level, x, y, z, yaw, pitch);
        if (cooldownSeconds > 0) {
            cooldowns.put(player.getUUID() + ":" + command,
                    System.currentTimeMillis() + cooldownSeconds * 1000L);
        }
        message(player, messages.getColored("commands.teleport.done"));
    }

    public void cancel(ServerPlayer player, String reason) {
        Pending entry = pending.remove(player.getUUID());
        if (entry == null) {
            return;
        }
        if (entry.task != null) {
            entry.task.cancel();
        }
        if (reason != null) {
            message(player, reason);
        }
    }

    public void cancelOnDamage(ServerPlayer player) {
        cancel(player, messages.getColored("commands.teleport.cancel_damage"));
    }

    public void cancelOnLogout(ServerPlayer player) {
        cancel(player, null);
    }

    public void cancelAll() {
        for (Pending entry : pending.values()) {
            if (entry.task != null) {
                entry.task.cancel();
            }
        }
        pending.clear();
        cooldowns.clear();
    }

    public int cooldownRemaining(ServerPlayer player, String command) {
        Long until = cooldowns.get(player.getUUID() + ":" + command);
        if (until == null) {
            return 0;
        }
        long remaining = until - System.currentTimeMillis();
        if (remaining <= 0) {
            cooldowns.remove(player.getUUID() + ":" + command);
            return 0;
        }
        return (int) Math.ceil(remaining / 1000.0);
    }

    private void message(ServerPlayer player, String text) {
        player.displayClientMessage(Component.literal(text), false);
    }

    private static final class Pending {
        private final ServerPlayer player;
        private final ServerLevel level;
        private final double x;
        private final double y;
        private final double z;
        private final float yaw;
        private final float pitch;
        private final String command;
        private final double startX;
        private final double startY;
        private final double startZ;
        private final String startWorld;
        private final int cooldownSeconds;
        private final boolean recordBack;
        private Scheduler.RepeatingTask task;

        private Pending(ServerPlayer player, ServerLevel level, double x, double y, double z,
                        float yaw, float pitch, String command,
                        double startX, double startY, double startZ, String startWorld,
                        int cooldownSeconds, boolean recordBack) {
            this.player = player;
            this.level = level;
            this.x = x;
            this.y = y;
            this.z = z;
            this.yaw = yaw;
            this.pitch = pitch;
            this.command = command;
            this.startX = startX;
            this.startY = startY;
            this.startZ = startZ;
            this.startWorld = startWorld;
            this.cooldownSeconds = cooldownSeconds;
            this.recordBack = recordBack;
        }
    }
}