package dev.pi.module.menus;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

final class MenusListener {

    private final MenusModule module;
    private final Map<UUID, Long> lastUse = new ConcurrentHashMap<>();

    MenusListener(MenusModule module) {
        this.module = module;
    }

    @SubscribeEvent
    public void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        handle(event, event.getItemStack());
    }

    @SubscribeEvent
    public void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        handle(event, event.getItemStack());
    }

    @SubscribeEvent
    public void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        handle(event, event.getItemStack());
    }

    @SubscribeEvent
    public void onEntityInteractSpecific(PlayerInteractEvent.EntityInteractSpecific event) {
        handle(event, event.getItemStack());
    }

    @SubscribeEvent
    public void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            UUID id = player.getUUID();
            lastUse.remove(id);
            module.clearPlayerState(id);
        }
    }

    private void handle(PlayerInteractEvent event, ItemStack stack) {
        if (event.getLevel().isClientSide()) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (!module.triggerEnabled()) {
            return;
        }
        String menuId = module.menuItemTarget(stack);
        if (menuId == null) {
            return;
        }
        long now = System.currentTimeMillis();
        Long last = lastUse.get(player.getUUID());
        if (last == null || now - last >= 150L) {
            lastUse.put(player.getUUID(), now);
            module.openMenu(player, menuId, "item");
        }
        cancel(event);
    }

    private static void cancel(PlayerInteractEvent event) {
        if (event instanceof PlayerInteractEvent.RightClickBlock block) {
            block.setCanceled(true);
            block.setCancellationResult(InteractionResult.SUCCESS);
        } else if (event instanceof PlayerInteractEvent.RightClickItem item) {
            item.setCanceled(true);
            item.setCancellationResult(InteractionResult.SUCCESS);
        } else if (event instanceof PlayerInteractEvent.EntityInteract interact) {
            interact.setCanceled(true);
            interact.setCancellationResult(InteractionResult.SUCCESS);
        } else if (event instanceof PlayerInteractEvent.EntityInteractSpecific specific) {
            specific.setCanceled(true);
            specific.setCancellationResult(InteractionResult.SUCCESS);
        }
    }
}
