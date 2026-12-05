package dev.pi.module.economy;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;

import java.util.Map;

public final class ShopMenu extends ChestMenu {

    private final ShopService shop;
    private final ShopDefinition definition;
    private final Container container;
    private final Map<Integer, ShopItem> items;

    public ShopMenu(MenuType<?> type,
                    int id,
                    Inventory inventory,
                    Container container,
                    int rows,
                    ShopService shop,
                    ShopDefinition definition,
                    Map<Integer, ShopItem> items) {
        super(type, id, inventory, container, rows);
        this.shop = shop;
        this.definition = definition;
        this.container = container;
        this.items = items;
    }

    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player player) {
        if (player instanceof ServerPlayer serverPlayer
                && slotId >= 0
                && slotId < container.getContainerSize()) {
            ShopItem item = items.get(slotId);
            if (item != null) {
                shop.handleClick(serverPlayer, definition, item, button);
            }
        }
        broadcastChanges();
    }
}