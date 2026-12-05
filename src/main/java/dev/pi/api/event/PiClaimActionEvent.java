package dev.pi.api.event;

import dev.pi.api.claim.ClaimProvider;
import net.minecraft.core.BlockPos;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;

import java.util.UUID;

public final class PiClaimActionEvent extends Event implements ICancellableEvent {

    private final UUID player;
    private final ClaimProvider.ClaimAction action;
    private final String world;
    private final BlockPos pos;
    private final ClaimProvider.ClaimInfo claim;

    public PiClaimActionEvent(UUID player, ClaimProvider.ClaimAction action,
                              String world, BlockPos pos, ClaimProvider.ClaimInfo claim) {
        this.player = player;
        this.action = action;
        this.world = world;
        this.pos = pos;
        this.claim = claim;
    }

    public UUID player() {
        return player;
    }

    public ClaimProvider.ClaimAction action() {
        return action;
    }

    public String world() {
        return world;
    }

    public BlockPos pos() {
        return pos;
    }

    public ClaimProvider.ClaimInfo claim() {
        return claim;
    }
}