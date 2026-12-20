package dev.pi.api.menu;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

public interface MenuItemService {

    boolean isAvailable();

    ItemStack createMenuStack(ServerPlayer player);
}
