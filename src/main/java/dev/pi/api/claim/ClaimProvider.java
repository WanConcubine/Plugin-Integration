package dev.pi.api.claim;

import net.minecraft.core.BlockPos;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public interface ClaimProvider {

    boolean isAvailable();

    String providerId();

    Optional<ClaimInfo> claimAt(String world, int chunkX, int chunkZ);

    boolean isAllowed(UUID player, ClaimAction action, String world, BlockPos pos);

    record ClaimInfo(UUID owner, Set<UUID> trusted, Map<String, String> flags, String providerId) {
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