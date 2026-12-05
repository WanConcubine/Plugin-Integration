package dev.pi.module.economy;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

public record ShopItem(
        String key,
        int slot,
        Item item,
        int amount,
        long buy,
        long sell
) {
    public ItemStack createStack() {
        return new ItemStack(item, amount);
    }
}