package dev.pi.module.audit;

import java.util.UUID;

public record AuditRecord(
        long id,
        long timestamp,
        String action,
        UUID playerUuid,
        String playerName,
        String world,
        int x,
        int y,
        int z,
        String targetId,
        String oldState,
        String newState,
        String itemData,
        String source,
        boolean rolledBack,
        Long rollbackOf
) {

    public static AuditRecord create(String action,
                                     UUID playerUuid,
                                     String playerName,
                                     String world,
                                     int x,
                                     int y,
                                     int z,
                                     String targetId,
                                     String oldState,
                                     String newState,
                                     String itemData,
                                     String source) {
        return new AuditRecord(-1L, System.currentTimeMillis(), action, playerUuid, playerName,
                world, x, y, z, targetId, oldState, newState, itemData, source, false, null);
    }
}