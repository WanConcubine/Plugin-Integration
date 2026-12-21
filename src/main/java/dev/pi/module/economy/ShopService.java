package dev.pi.module.economy;

import dev.pi.api.economy.EconomyService;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;
import net.neoforged.fml.loading.FMLPaths;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class ShopService {

    private static final int CLICK_COOLDOWN_MS = 250;
    private static final int DEFAULT_SIZE = 27;

    private final EconomyModule module;
    private final Path file;
    private final Map<UUID, Long> lastClicks = new ConcurrentHashMap<>();

    private volatile ShopDefinition definition;

    public ShopService(EconomyModule module) {
        this.module = module;
        this.file = FMLPaths.CONFIGDIR.get().resolve("pi").resolve("shop.yml");
        this.definition = new ShopDefinition(module.messages().get("defaults.shop.title"), DEFAULT_SIZE, Map.of());
    }

    public int reload() {
        this.definition = ShopLoader.load(file, DEFAULT_SIZE,
                module.messages().get("defaults.shop.title"), module.messages().language());
        return definition.items().size();
    }

    public boolean open(ServerPlayer player) {
        ShopDefinition current = definition;
        if (current == null || current.items().isEmpty()) {
            player.displayClientMessage(msg("shop.no_items"), false);
            return false;
        }
        SimpleContainer container = new SimpleContainer(current.size());
        Map<Integer, ShopItem> clickable = new HashMap<>();
        EconomySettings settings = module.settings();
        for (ShopItem item : current.items().values()) {
            clickable.put(item.slot(), item);
            container.setItem(item.slot(), displayStack(item, settings));
        }

        int rows = current.size() / 9;
        MenuType<?> type = switch (rows) {
            case 1 -> MenuType.GENERIC_9x1;
            case 2 -> MenuType.GENERIC_9x2;
            case 3 -> MenuType.GENERIC_9x3;
            case 4 -> MenuType.GENERIC_9x4;
            case 5 -> MenuType.GENERIC_9x5;
            default -> MenuType.GENERIC_9x6;
        };
        player.closeContainer();
        player.openMenu(new SimpleMenuProvider(
                (id, inventory, p) -> new ShopMenu(type, id, inventory, container, rows,
                        this, current, clickable),
                Component.literal(color(current.title()))));
        return true;
    }

    public void handleClick(ServerPlayer player, ShopDefinition definition, ShopItem item, int button) {
        if (module.service() == null || !module.service().isAvailable()) {
            player.displayClientMessage(msg("shop.unavailable"), false);
            return;
        }
        long now = System.currentTimeMillis();
        Long last = lastClicks.get(player.getUUID());
        if (last != null && now - last < CLICK_COOLDOWN_MS) {
            return;
        }
        lastClicks.put(player.getUUID(), now);
        if (button == 1) {
            sell(player, item);
        } else {
            buy(player, item);
        }
    }

    private void buy(ServerPlayer player, ShopItem item) {
        EconomySettings settings = module.settings();
        if (item.buy() <= 0) {
            player.displayClientMessage(msg("shop.not_selling"), false);
            return;
        }
        ItemStack stack = item.createStack();
        EconomyService.EconomyResult result = module.service().withdraw(
                player.getUUID(), item.buy(), "shop:buy", "shop:" + item.key());
        if (result.status() != EconomyService.Status.SUCCESS) {
            player.displayClientMessage(msg("shop.buy_failed", result.message()), false);
            return;
        }
        Inventory inventory = player.getInventory();
        String displayName = stackName(item.createStack());
        boolean added = inventory.add(stack);
        if (!added) {
            int addedCount = item.amount() - stack.getCount();
            if (addedCount > 0) {
                removeMatching(inventory, item.createStack(), addedCount);
            }
            module.service().deposit(player.getUUID(), item.buy(), "shop:refund", "shop:" + item.key());
            player.displayClientMessage(msg("shop.inventory_full_refund"), false);
            return;
        }
        inventory.setChanged();
        player.displayClientMessage(msg("shop.bought", item.amount(), displayName,
                settings.format(item.buy())), false);
    }

    private void sell(ServerPlayer player, ShopItem item) {
        EconomySettings settings = module.settings();
        if (item.sell() <= 0) {
            player.displayClientMessage(msg("shop.not_buying"), false);
            return;
        }
        Inventory inventory = player.getInventory();
        ItemStack template = item.createStack();
        int available = countMatching(inventory, template);
        if (available < item.amount()) {
            player.displayClientMessage(msg("shop.not_enough_items", item.amount()), false);
            return;
        }
        removeMatching(inventory, template, item.amount());
        EconomyService.EconomyResult result = module.service().deposit(
                player.getUUID(), item.sell(), "shop:sell", "shop:" + item.key());
        if (result.status() != EconomyService.Status.SUCCESS) {
            inventory.add(template);
            inventory.setChanged();
            player.displayClientMessage(msg("shop.sell_failed", result.message()), false);
            return;
        }
        inventory.setChanged();
        player.displayClientMessage(msg("shop.sold", item.amount(), stackName(template),
                settings.format(item.sell())), false);
    }

    private ItemStack displayStack(ShopItem item, EconomySettings settings) {
        ItemStack stack = item.createStack();
        Component name = Component.literal(color("&f" + stackName(item.createStack())));
        stack.set(DataComponents.CUSTOM_NAME, name);
        stack.set(DataComponents.LORE, new ItemLore(List.of(
                msg("shop.lore.buy", item.buy() > 0 ? settings.format(item.buy()) : msg("shop.lore.none_sell")),
                msg("shop.lore.sell", item.sell() > 0 ? settings.format(item.sell()) : msg("shop.lore.none_buy")),
                msg("shop.lore.hint")
        )));
        return stack;
    }

    private int countMatching(Inventory inventory, ItemStack template) {
        NonNullList<ItemStack> items = inventory.items;
        int count = 0;
        for (ItemStack stack : items) {
            if (!stack.isEmpty() && ItemStack.isSameItemSameComponents(stack, template)) {
                count += stack.getCount();
            }
        }
        return count;
    }

    private void removeMatching(Inventory inventory, ItemStack template, int count) {
        NonNullList<ItemStack> items = inventory.items;
        int remaining = count;
        for (int index = 0; index < items.size() && remaining > 0; index++) {
            ItemStack stack = items.get(index);
            if (stack.isEmpty() || !ItemStack.isSameItemSameComponents(stack, template)) {
                continue;
            }
            int take = Math.min(remaining, stack.getCount());
            stack.shrink(take);
            remaining -= take;
        }
        inventory.setChanged();
    }

    private static String stackName(ItemStack stack) {
        return stack.getHoverName().getString();
    }

    private Component msg(String key, Object... args) {
        return Component.literal(module.messages().getColored(key, args));
    }

    private static String color(String raw) {
        return raw == null ? "" : raw.replace('&', '§');
    }

    public void clearPlayer(UUID player) {
        lastClicks.remove(player);
    }

    public void clear() {
        lastClicks.clear();
    }
}