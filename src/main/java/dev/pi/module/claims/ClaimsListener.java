package dev.pi.module.claims;

import dev.pi.api.claim.ClaimProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;

public final class ClaimsListener {

    private final ClaimsModule module;

    public ClaimsListener(ClaimsModule module) {
        this.module = module;
    }

    @SubscribeEvent
    public void onBreak(BlockEvent.BreakEvent event) {
        if (!module.isEnabled() || !(event.getPlayer() instanceof ServerPlayer player)
                || !(event.getLevel() instanceof Level level)) {
            return;
        }
        if (!allowed(player, ClaimProvider.ClaimAction.BREAK, level, event.getPos())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (!module.isEnabled() || !(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Level level = event.getBlockSnapshot().getLevel() instanceof Level world ? world : null;
        if (level != null
                && !allowed(player, ClaimProvider.ClaimAction.BUILD, level, event.getBlockSnapshot().getPos())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!module.isEnabled() || !(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (player.getMainHandItem().getItem() instanceof net.minecraft.world.item.BlockItem) {
            return;
        }
        if (!allowed(player, ClaimProvider.ClaimAction.INTERACT, event.getLevel(), event.getPos())) {
            event.setCanceled(true);
            event.setCancellationResult(net.minecraft.world.InteractionResult.FAIL);
        }
    }

    @SubscribeEvent
    public void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (module.isEnabled() && event.getEntity() instanceof ServerPlayer player
                && !allowed(player, ClaimProvider.ClaimAction.INTERACT, event.getLevel(),
                event.getTarget().blockPosition())) {
            event.setCanceled(true);
            event.setCancellationResult(net.minecraft.world.InteractionResult.FAIL);
        }
    }

    @SubscribeEvent
    public void onDamage(LivingIncomingDamageEvent event) {
        if (!module.isEnabled() || !(event.getEntity() instanceof ServerPlayer victim)) {
            return;
        }
        if (!(event.getSource().getEntity() instanceof ServerPlayer attacker)
                || attacker.getUUID().equals(victim.getUUID())) {
            return;
        }
        if (!allowed(victim, ClaimProvider.ClaimAction.PVP, victim.serverLevel(), victim.blockPosition())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public void onExplosion(ExplosionEvent.Detonate event) {
        if (!module.isEnabled() || module.service() == null) {
            return;
        }
        String world = event.getLevel().dimension().location().toString();
        event.getAffectedBlocks().removeIf(pos ->
                !module.service().isAllowed(null, ClaimProvider.ClaimAction.EXPLOSION, world, pos));
    }

    private boolean allowed(ServerPlayer player, ClaimProvider.ClaimAction action, Level level, BlockPos pos) {
        if (module.service() == null) {
            return true;
        }
        return module.service().isAllowed(player.getUUID(), action,
                level.dimension().location().toString(), pos);
    }
}