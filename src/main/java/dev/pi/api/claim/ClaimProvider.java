package dev.pi.api.claim;

import net.minecraft.core.BlockPos;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public interface ClaimProvider {

    boolean isAvailable();

    String providerId();

    Optional<ClaimInfo> claimAt(String world, int chunkX, int chunkZ);

    boolean isAllowed(UUID player, ClaimAction action, String world, BlockPos pos);

    default int count(UUID player) {
        return 0;
    }

    default List<ClaimCount> top(int limit) {
        return List.of();
    }

    record ClaimInfo(UUID owner, Set<UUID> trusted, Map<String, String> flags, String providerId) {
    }

    record ClaimCount(UUID owner, int claims) {
    }

    enum ClaimAction {
        BUILD,
        BREAK,
        INTERACT,
        PVP,
        EXPLOSION,
        ENTRY,
        ITEM_PICKUP
    }
}