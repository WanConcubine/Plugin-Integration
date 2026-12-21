package dev.pi.core.permission;

import net.minecraft.server.level.ServerPlayer;

public interface ExternalPermissionBridge {

    boolean available();

    String providerId();

    Boolean has(ServerPlayer player, String node);

    String prefix(ServerPlayer player);

    String suffix(ServerPlayer player);

    default String version() {
        return "";
    }
}
