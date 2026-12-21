package dev.pi.module.menus;

import dev.pi.api.event.PiMenuOpenEvent;
import dev.pi.api.menu.MenuItemService;
import dev.pi.api.menu.MenuItemServiceRegistry;
import dev.pi.api.module.ModuleContext;
import dev.pi.api.module.PiModule;
import dev.pi.api.placeholder.PlaceholderService.PlaceholderContext;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class MenusModule implements PiModule, MenuItemService {

    private static final String MENU_ITEM_TAG = "pi_menu_item";

    private final MenuItemServiceRegistry menuItemRegistry;
    private volatile ModuleContext ctx;
    private volatile Map<String, MenuDefinition> menus = Map.of();
    private volatile MenuTriggerSettings trigger = new MenuTriggerSettings(
            true, "main", "minecraft:compass", "", List.of(), true);
    private volatile MenusListener listener;
    private volatile boolean enabled;
    private volatile int clickCooldownMs = 250;
    private volatile int defaultSize = 27;

    private final Map<UUID, Long> lastClicks = new ConcurrentHashMap<>();

    public MenusModule(MenuItemServiceRegistry menuItemRegistry) {
        this.menuItemRegistry = menuItemRegistry;
    }

    @Override
    public String id() {
        return "menus";
    }

    public dev.pi.api.message.MessageService messages() {
        return ctx.messages();
    }

    @Override
    public void onRegister(ModuleContext ctx) {
        this.ctx = ctx;
        readSettings();
        this.menus = MenuLoader.load(menuDirectory(), defaultSize, ctx.messages().language());
        ctx.commands().registerSubcommand(this, "pi", MenusCommands.piRoot(this));
        ctx.commands().register(this, MenusCommands.aliasRoot(this), Set.of());
    }

    @Override
    public void onEnable(ModuleContext ctx) {
        this.ctx = ctx;
        readSettings();
        this.menus = MenuLoader.load(menuDirectory(), defaultSize, ctx.messages().language());
        this.listener = new MenusListener(this);
        ctx.events().register(this, listener);
        this.enabled = true;
        menuItemRegistry.install(this);
        ctx.logger().info("menus enabled: {} menu(s), click_cooldown={}ms, menu_item={}",
                menus.size(), clickCooldownMs, trigger.enabled());
    }

    @Override
    public void reloadConfig(ModuleContext ctx) {
        int count = reload();
        ctx.logger().info("menus config reloaded: {} menu(s), click_cooldown={}ms", count, clickCooldownMs);
    }

    @Override
    public void onDisable(ModuleContext ctx) {
        enabled = false;
        menuItemRegistry.uninstall(this);
        if (listener != null) {
            ctx.events().unregisterAll(this);
            listener = null;
        }
        lastClicks.clear();
    }

    public int reload() {
        if (ctx == null) {
            return 0;
        }
        readSettings();
        this.menus = MenuLoader.load(menuDirectory(), defaultSize, ctx.messages().language());
        return menus.size();
    }

    private void readSettings() {
        if (ctx == null) {
            return;
        }
        clickCooldownMs = Math.max(0, ctx.config().getInt("click_cooldown_ms", 250));
        defaultSize = clampSize(ctx.config().getInt("default_size", 27));
        trigger = MenuTriggerSettings.from(ctx.config(), ctx.messages());
    }

    private Path menuDirectory() {
        return FMLPaths.CONFIGDIR.get().resolve("pi").resolve("menus");
    }

    public boolean openMenu(ServerPlayer player, String menuId, String source) {
        if (!enabled) {
            player.displayClientMessage(msg("common.module_unavailable", "menus"), false);
            return false;
        }
        MenuDefinition definition = menus.get(menuId.toLowerCase(Locale.ROOT));
        if (definition == null) {
            player.displayClientMessage(msg("menus.not_found", menuId), false);
            return false;
        }
        if (!hasPermission(player, definition.permission())) {
            player.displayClientMessage(msg("menus.no_permission"), false);
            return false;
        }
        PiMenuOpenEvent event = new PiMenuOpenEvent(player.getUUID(), definition.id(), source);
        NeoForge.EVENT_BUS.post(event);
        if (event.isCanceled()) {
            return false;
        }

        SimpleContainer container = new SimpleContainer(definition.size());
        Map<Integer, MenuItemDefinition> clickable = new HashMap<>();
        for (MenuItemDefinition item : definition.items()) {
            boolean allowed = conditionsMet(player, item.conditions());
            if (allowed) {
                clickable.put(item.slot(), item);
                container.setItem(item.slot(), createItem(player, item));
            } else {
                container.setItem(item.slot(), disabledItem());
            }
        }

        int rows = definition.size() / 9;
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
                (id, inventory, p) -> new MenuChestMenu(type, id, inventory, container, rows,
                        this, definition, clickable),
                text(player, definition.title())));
        playSound(player, definition.openSound(), 1.0F, 1.0F);
        return true;
    }

    public void handleClick(ServerPlayer player, MenuDefinition definition, MenuItemDefinition item) {
        if (!enabled) {
            return;
        }
        long now = System.currentTimeMillis();
        Long last = lastClicks.get(player.getUUID());
        if (last != null && now - last < clickCooldownMs) {
            return;
        }
        lastClicks.put(player.getUUID(), now);

        for (MenuItemDefinition.MenuAction action : item.actions()) {
            switch (action.type().toLowerCase(Locale.ROOT)) {
                case "message" -> player.displayClientMessage(
                        text(player, action.message() == null ? "" : action.message()), false);
                case "command" -> execute(player, action.command(), false);
                case "console" -> execute(player, action.command(), true);
                case "sound" -> playSound(player, action.sound(), action.volume(), action.pitch());
                case "open_menu" -> {
                    if (action.menu() != null) {
                        openMenu(player, action.menu(), "item");
                    }
                    return;
                }
                case "close" -> {
                    player.closeContainer();
                    return;
                }
                default -> {
                    // unknown action types are ignored to keep the menu usable
                }
            }
        }
    }

    private void execute(ServerPlayer player, String command, boolean console) {
        if (command == null || command.isBlank()) {
            return;
        }
        String resolved = resolve(player, command).trim();
        if (resolved.startsWith("/")) {
            resolved = resolved.substring(1);
        }
        if (resolved.isEmpty()) {
            return;
        }
        var source = console ? player.getServer().createCommandSourceStack() : player.createCommandSourceStack();
        player.getServer().getCommands().performPrefixedCommand(source, "/" + resolved);
    }

    private ItemStack createItem(ServerPlayer player, MenuItemDefinition item) {
        ResourceLocation location = ResourceLocation.tryParse(item.material());
        Item material = location == null
                ? Items.BARRIER
                : BuiltInRegistries.ITEM.getOptional(location).orElse(Items.BARRIER);
        ItemStack stack = new ItemStack(material, item.amount());
        stack.set(DataComponents.CUSTOM_NAME, text(player, item.name()));
        if (!item.lore().isEmpty()) {
            stack.set(DataComponents.LORE, new ItemLore(
                    item.lore().stream().map(line -> text(player, line)).toList()));
        }
        return stack;
    }

    private ItemStack disabledItem() {
        ItemStack stack = new ItemStack(Items.BARRIER);
        stack.set(DataComponents.CUSTOM_NAME, msg("menus.disabled.name"));
        stack.set(DataComponents.LORE, new ItemLore(List.of(msg("menus.disabled.lore"))));
        return stack;
    }

    private boolean conditionsMet(ServerPlayer player, List<MenuItemDefinition.MenuCondition> conditions) {
        for (MenuItemDefinition.MenuCondition condition : conditions) {
            boolean passed = switch (condition.type().toLowerCase(Locale.ROOT)) {
                case "permission" -> hasPermission(player, condition.node());
                case "placeholder" -> compare(
                        resolve(player, condition.placeholder()),
                        condition.operator(),
                        resolve(player, condition.value()));
                default -> false;
            };
            if (!passed) {
                return false;
            }
        }
        return true;
    }

    private boolean hasPermission(ServerPlayer player, String node) {
        if (node == null || node.isBlank()) {
            return true;
        }
        if (player.hasPermissions(2)) {
            return true;
        }
        return ctx != null && ctx.permissions().has(player.getUUID(), node);
    }

    private boolean compare(String left, String operator, String right) {
        String op = operator == null ? "==" : operator.trim();
        if (right == null) {
            right = "";
        }
        try {
            double l = Double.parseDouble(left.trim());
            double r = Double.parseDouble(right.trim());
            return switch (op) {
                case ">=" -> l >= r;
                case "<=" -> l <= r;
                case ">" -> l > r;
                case "<" -> l < r;
                case "!=" -> l != r;
                default -> l == r;
            };
        } catch (NumberFormatException ignored) {
            return switch (op) {
                case "!=" -> !left.equals(right);
                case "contains" -> left.contains(right);
                default -> left.equals(right);
            };
        }
    }

    private String resolve(ServerPlayer player, String raw) {
        if (raw == null) {
            return "";
        }
        if (ctx == null) {
            return raw;
        }
        PlaceholderContext context = new PlaceholderContext(player.getUUID(),
                player.serverLevel().dimension().location().toString(),
                player.blockPosition());
        return ctx.placeholders().resolve(raw, context);
    }

    private Component text(ServerPlayer player, String raw) {
        return Component.literal(resolve(player, raw).replace('&', '§'));
    }

    private void playSound(ServerPlayer player, String soundId, float volume, float pitch) {
        if (soundId == null || soundId.isBlank()) {
            return;
        }
        ResourceLocation location = ResourceLocation.tryParse(soundId);
        if (location == null) {
            return;
        }
        var sound = BuiltInRegistries.SOUND_EVENT.get(location);
        if (sound != null) {
            player.playNotifySound(sound, SoundSource.MASTER, volume, pitch);
        }
    }

    public boolean triggerEnabled() {
        return enabled && trigger.enabled();
    }

    public String menuItemTarget(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) {
            return null;
        }
        String target = data.copyTag().getString(MENU_ITEM_TAG);
        return target == null || target.isBlank() ? null : target;
    }

    @Override
    public boolean isAvailable() {
        return triggerEnabled();
    }

    @Override
    public ItemStack createMenuStack(ServerPlayer player) {
        ItemStack stack = createTriggerStack(player);
        return stack == null ? ItemStack.EMPTY : stack;
    }

    private ItemStack createTriggerStack(ServerPlayer player) {
        if (!triggerEnabled()) {
            return null;
        }
        ResourceLocation location = ResourceLocation.tryParse(trigger.material());
        Item material = location == null
                ? Items.COMPASS
                : BuiltInRegistries.ITEM.getOptional(location).orElse(Items.COMPASS);
        ItemStack stack = new ItemStack(material);
        String resolvedName = resolve(player, trigger.name());
        if (!resolvedName.isBlank()) {
            stack.set(DataComponents.CUSTOM_NAME, Component.literal(resolvedName.replace('&', '§')));
        }
        if (!trigger.lore().isEmpty()) {
            stack.set(DataComponents.LORE, new ItemLore(trigger.lore().stream()
                    .<Component>map(line -> Component.literal(resolve(player, line).replace('&', '§')))
                    .toList()));
        }
        if (trigger.glow()) {
            stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        }
        CustomData.update(DataComponents.CUSTOM_DATA, stack,
                tag -> tag.putString(MENU_ITEM_TAG, trigger.menuId()));
        return stack;
    }

    public boolean hasMenuItem(ServerPlayer player) {
        var inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            if (menuItemTarget(inventory.getItem(slot)) != null) {
                return true;
            }
        }
        return menuItemTarget(player.containerMenu.getCarried()) != null;
    }

    public boolean giveMenuItem(ServerPlayer player) {
        if (!enabled) {
            player.displayClientMessage(msg("common.module_unavailable", "menus"), false);
            return false;
        }
        if (!trigger.enabled()) {
            player.displayClientMessage(msg("menus.item.disabled"), false);
            return false;
        }
        if (hasMenuItem(player)) {
            player.displayClientMessage(msg("menus.item.already_have"), false);
            return false;
        }
        ItemStack stack = createTriggerStack(player);
        if (stack == null || !player.getInventory().add(stack)) {
            player.displayClientMessage(msg("menus.item.inventory_full"), false);
            return false;
        }
        player.getInventory().setChanged();
        player.displayClientMessage(msg("menus.item.got"), false);
        return true;
    }

    private Component msg(String key, Object... args) {
        ModuleContext current = ctx;
        return Component.literal(current == null ? key : current.messages().getColored(key, args));
    }

    void clearPlayerState(UUID player) {
        lastClicks.remove(player);
    }

    public boolean isEnabled() {
        return enabled;
    }

    public List<String> menuIds() {
        return menus.keySet().stream().sorted().toList();
    }

    private static int clampSize(int size) {
        int clamped = Math.max(9, Math.min(54, size));
        int remainder = clamped % 9;
        return remainder == 0 ? clamped : clamped + (9 - remainder);
    }
}