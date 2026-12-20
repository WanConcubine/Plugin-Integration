package dev.pi.module.commands;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

public final class CommandsListener {

    private final CommandsModule module;

    public CommandsListener(CommandsModule module) {
        this.module = module;
    }

    @SubscribeEvent
    public void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            module.store().seenLogin(player.getUUID());
        }
    }

    @SubscribeEvent
    public void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            module.store().seenLogout(player.getUUID());
            module.teleport().cancelOnLogout(player);
            module.onPlayerLogout(player.getUUID());
        }
    }

    @SubscribeEvent
    public void onDeath(LivingDeathEvent event) {
        if (!module.settings().backOnDeath() || !(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        module.store().setBack(player.getUUID(), new CommandsStore.Back(
                player.serverLevel().dimension().location().toString(),
                player.getX(), player.getY(), player.getZ(),
                player.getYRot(), player.getXRot(), "death"));
    }

    @SubscribeEvent
    public void onDamage(LivingIncomingDamageEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            module.teleport().cancelOnDamage(player);
        }
    }
}