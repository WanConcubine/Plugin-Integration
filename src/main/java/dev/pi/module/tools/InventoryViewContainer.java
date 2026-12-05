package dev.pi.module.tools;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

public final class InventoryViewContainer implements Container {

    private static final int VIEW_SIZE = 45;
    private static final int BACKING_SIZE = 41;

    private final ServerPlayer target;

    public InventoryViewContainer(ServerPlayer target) {
        this.target = target;
    }

    @Override
    public int getContainerSize() {
        return VIEW_SIZE;
    }

    @Override
    public boolean isEmpty() {
        for (int index = 0; index < BACKING_SIZE; index++) {
            if (!target.getInventory().getItem(index).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    @Override
    public ItemStack getItem(int slot) {
        return slot < 0 || slot >= BACKING_SIZE
                ? ItemStack.EMPTY : target.getInventory().getItem(slot);
    }

    @Override
    public ItemStack removeItem(int slot, int count) {
        if (slot < 0 || slot >= BACKING_SIZE) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = target.getInventory().getItem(slot);
        if (stack.isEmpty()) {
            return ItemStack.EMPTY;
        }
        ItemStack removed = stack.split(count);
        target.getInventory().setChanged();
        return removed;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        if (slot < 0 || slot >= BACKING_SIZE) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = target.getInventory().getItem(slot);
        target.getInventory().setItem(slot, ItemStack.EMPTY);
        return stack;
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        if (slot >= 0 && slot < BACKING_SIZE) {
            target.getInventory().setItem(slot, stack);
            target.getInventory().setChanged();
        }
    }

    @Override
    public int getMaxStackSize() {
        return 64;
    }

    @Override
    public void setChanged() {
        target.getInventory().setChanged();
    }

    @Override
    public boolean stillValid(Player player) {
        return !target.isRemoved();
    }

    @Override
    public void clearContent() {
        for (int index = 0; index < BACKING_SIZE; index++) {
            target.getInventory().setItem(index, ItemStack.EMPTY);
        }
        target.getInventory().setChanged();
    }
}