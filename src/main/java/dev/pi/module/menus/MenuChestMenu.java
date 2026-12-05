package dev.pi.module.menus;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;

import java.util.Map;

public final class MenuChestMenu extends ChestMenu {

    private final MenusModule module;
    private final MenuDefinition definition;
    private final Container container;
    private final Map<Integer, MenuItemDefinition> items;

    public MenuChestMenu(MenuType<?> type,
                         int id,
                         Inventory inventory,
                         Container container,
                         int rows,
                         MenusModule module,
                         MenuDefinition definition,
                         Map<Integer, MenuItemDefinition> items) {
        super(type, id, inventory, container, rows);
        this.module = module;
        this.definition = definition;
        this.container = container;
        this.items = items;
    }

    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player player) {
        if (player instanceof ServerPlayer serverPlayer
                && slotId >= 0
                && slotId < container.getContainerSize()) {
            MenuItemDefinition item = items.get(slotId);
            if (item != null) {
                module.handleClick(serverPlayer, definition, item);
            }
        }
        broadcastChanges();
    }
}