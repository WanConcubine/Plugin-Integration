package dev.pi.module.tools;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

public final class ToolsListener {

    private final ToolsModule module;

    public ToolsListener(ToolsModule module) {
        this.module = module;
    }

    @SubscribeEvent
    public void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!module.isEnabled()) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (module.maintenance() && !module.canBypassMaintenance(player)) {
            player.connection.disconnect(Component.literal(module.maintenanceKickMessage()));
            return;
        }
        module.onPlayerLogin(player);
    }
}