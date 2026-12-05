package dev.pi.module.tools;

import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;

public final class ToolsChestMenu extends ChestMenu {

    private final boolean editable;
    private final int interactiveSize;
    private final int containerSize;

    public ToolsChestMenu(MenuType<?> type,
                          int id,
                          Inventory inventory,
                          Container container,
                          int rows,
                          boolean editable,
                          int interactiveSize) {
        super(type, id, inventory, container, rows);
        this.editable = editable;
        this.interactiveSize = interactiveSize;
        this.containerSize = rows * 9;
    }

    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player player) {
        boolean containerSlot = slotId >= 0 && slotId < containerSize;
        if (editable && (!containerSlot || slotId < interactiveSize)) {
            super.clicked(slotId, button, clickType, player);
        }
        broadcastChanges();
    }
}