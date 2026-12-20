package dev.pi.module.tools;

import dev.pi.api.economy.EconomyService;
import dev.pi.api.module.ModuleContext;
import dev.pi.api.module.PiModule;
import dev.pi.module.menus.MenusModule;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

public final class ToolsModule implements PiModule {

    private final MenusModule menus;

    private volatile ModuleContext ctx;
    private volatile ToolsSettings settings;
    private volatile ToolsStore store;
    private volatile ToolsListener listener;
    private volatile boolean enabled;
    private volatile boolean maintenance;
    private volatile String motdLine1;
    private volatile String motdLine2;

    private final Map<String, Long> cooldowns = new ConcurrentHashMap<>();
    private final Set<String> autoClaimed = ConcurrentHashMap.newKeySet();

    public ToolsModule(MenusModule menus) {
        this.menus = menus;
    }

    @Override
    public String id() {
        return "tools";
    }

    @Override
    public void onRegister(ModuleContext ctx) {
        this.ctx = ctx;
        this.settings = ToolsSettings.from(ctx.config());
        this.store = new ToolsStore(ctx.storage().namespace("tools"));
        ctx.commands().register(this, ToolsCommands.kitRoot(this), Set.of());
        ctx.commands().registerSubcommand(this, "pi", ToolsCommands.piRoot(this));
    }

    @Override
    public void onEnable(ModuleContext ctx) {
        this.ctx = ctx;
        this.settings = ToolsSettings.from(ctx.config());
        this.store = new ToolsStore(ctx.storage().namespace("tools"));
        try {
            store.init().join();
        } catch (RuntimeException ex) {
            ctx.logger().error("tools storage init failed", ex);
            throw ex;
        }
        persistWrite("kit cooldown cleanup", () -> store.deleteExpired(System.currentTimeMillis()));
        cooldowns.clear();
        cooldowns.putAll(store.loadCooldowns());
        autoClaimed.clear();
        autoClaimed.addAll(store.loadAutoClaims());
        maintenance = settings.maintenanceEnabled();
        motdLine1 = settings.motdLine1();
        motdLine2 = settings.motdLine2();
        applyMotd(ServerLifecycleHooks.getCurrentServer());
        listener = new ToolsListener(this);
        ctx.events().register(this, listener);
        enabled = true;
        ctx.logger().info("tools enabled (motd={}, maintenance={}, kits={}, invsee={}, enderchest={})",
                settings.motdEnabled(), maintenance, settings.kits().size(),
                settings.invseeEnabled(), settings.enderchestEnabled());
    }

    @Override
    public void reloadConfig(ModuleContext ctx) {
        this.settings = ToolsSettings.from(ctx.config());
        this.maintenance = settings.maintenanceEnabled();
        this.motdLine1 = settings.motdLine1();
        this.motdLine2 = settings.motdLine2();
        applyMotd(ServerLifecycleHooks.getCurrentServer());
        ctx.logger().info("tools config reloaded (motd={}, maintenance={}, kits={}, invsee={}, enderchest={})",
                settings.motdEnabled(), maintenance, settings.kits().size(),
                settings.invseeEnabled(), settings.enderchestEnabled());
    }

    @Override
    public void onDisable(ModuleContext ctx) {
        enabled = false;
        if (listener != null) {
            ctx.events().unregisterAll(this);
            listener = null;
        }
        cooldowns.clear();
        autoClaimed.clear();
    }

    public void setMaintenance(boolean value) {
        maintenance = value;
        Path file = configFile();
        ToolsConfigWriter.update(file, root -> ToolsConfigWriter.child(root, "maintenance")
                .put("enabled", value));
    }

    public void setMotd(String line1, String line2) {
        motdLine1 = line1;
        motdLine2 = line2;
        applyMotd(ServerLifecycleHooks.getCurrentServer());
        ToolsConfigWriter.update(configFile(), root -> {
            Map<String, Object> motd = ToolsConfigWriter.child(root, "motd");
            motd.put("line1", line1);
            motd.put("line2", line2);
        });
    }

    private void applyMotd(MinecraftServer server) {
        if (server == null || !settings.motdEnabled()) {
            return;
        }
        String line1 = color(motdLine1 == null ? "" : motdLine1);
        String line2 = color(motdLine2 == null ? "" : motdLine2);
        server.setMotd(line2.isBlank() ? line1 : line1 + "\n" + line2);
        server.invalidateStatus();
    }

    public boolean claimKit(ServerPlayer player, ToolsSettings.KitDefinition kit) {
        if (!settings.kitsEnabled()) {
            message(player, "礼包功能已禁用");
            return false;
        }
        if (!hasKitPermission(player, kit)) {
            message(player, "你没有权限领取该礼包");
            return false;
        }
        if (kit.autoGive()) {
            String key = ToolsStore.key(player.getUUID().toString(), kit.name());
            if (autoClaimed.contains(key)) {
                message(player, "该礼包仅自动发放一次，你已领取过");
                return false;
            }
            int given = grantAutoKit(player, kit);
            if (given <= 0) {
                message(player, "礼包配置无效或物品无法发放");
                return false;
            }
            message(player, "已领取礼包 " + kit.name() + "（" + given + " 件）");
            return true;
        }
        long remaining = cooldownRemaining(player.getUUID(), kit);
        if (remaining > 0) {
            message(player, "该礼包冷却中，剩余 " + duration(remaining));
            return false;
        }
        int given = giveItems(player, kit);
        if (given <= 0) {
            message(player, "礼包配置无效或物品无法发放");
            return false;
        }
        long until = kit.cooldownSeconds() <= 0 ? 0
                : System.currentTimeMillis() + kit.cooldownSeconds() * 1000L;
        if (until > 0) {
            cooldowns.put(ToolsStore.key(player.getUUID().toString(), kit.name()), until);
            persistCooldown(player.getUUID(), kit.name(), until);
        }
        message(player, "已领取礼包 " + kit.name() + "（" + given + " 件）");
        return true;
    }

    public void onPlayerLogin(ServerPlayer player) {
        if (!enabled || !settings.kitsEnabled()) {
            return;
        }
        for (ToolsSettings.KitDefinition kit : settings.kits().values()) {
            if (!kit.autoGive() || !hasKitPermission(player, kit)) {
                continue;
            }
            String key = ToolsStore.key(player.getUUID().toString(), kit.name());
            if (autoClaimed.contains(key)) {
                continue;
            }
            int given = grantAutoKit(player, kit);
            if (given <= 0) {
                continue;
            }
            message(player, "已自动发放新手礼包 " + kit.name() + "（" + given + " 件）");
        }
    }

    private int grantAutoKit(ServerPlayer player, ToolsSettings.KitDefinition kit) {
        int given = giveItems(player, kit);
        if (given > 0) {
            persistAutoClaimed(player.getUUID(), kit.name());
        }
        return given;
    }

    private void persistAutoClaimed(UUID player, String kit) {
        autoClaimed.add(ToolsStore.key(player.toString(), kit));
        ToolsStore target = store;
        persistWrite("auto claim " + kit, () -> target.markAutoClaimed(player, kit));
    }

    private void persistCooldown(UUID player, String kit, long until) {
        ToolsStore target = store;
        persistWrite("kit cooldown " + kit, () -> target.setCooldown(player, kit, until));
    }

    // Writes are queued on the single-threaded storage executor; shutdown drains the queue before closing.
    private void persistWrite(String description, Supplier<CompletableFuture<Void>> write) {
        persistWrite(description, write, 1);
    }

    private void persistWrite(String description, Supplier<CompletableFuture<Void>> write, int attempt) {
        CompletableFuture<Void> future;
        try {
            future = write.get();
        } catch (RuntimeException ex) {
            retryPersist(description, write, attempt, ex);
            return;
        }
        if (future == null) {
            return;
        }
        future.whenComplete((ignored, ex) -> {
            if (ex != null) {
                retryPersist(description, write, attempt, ex);
            }
        });
    }

    private void retryPersist(String description, Supplier<CompletableFuture<Void>> write,
                              int attempt, Throwable error) {
        if (attempt < 3) {
            CompletableFuture.delayedExecutor(200L * attempt, TimeUnit.MILLISECONDS)
                    .execute(() -> persistWrite(description, write, attempt + 1));
            return;
        }
        ModuleContext current = ctx;
        if (current != null) {
            current.logger().error("failed to persist {} after {} attempts", description, attempt, error);
        }
    }

    private boolean hasKitPermission(ServerPlayer player, ToolsSettings.KitDefinition kit) {
        return kit.permission() == null || kit.permission().isBlank()
                || player.hasPermissions(2)
                || (ctx != null && ctx.permissions().has(player.getUUID(), kit.permission()));
    }

    public boolean adminGive(ServerPlayer player, ToolsSettings.KitDefinition kit) {
        int given = giveItems(player, kit);
        if (given <= 0) {
            return false;
        }
        message(player, "已获得礼包 " + kit.name() + "（" + given + " 件）");
        return true;
    }

    private int giveItems(ServerPlayer player, ToolsSettings.KitDefinition kit) {
        int given = 0;
        for (ToolsSettings.KitItem spec : kit.items()) {
            ItemStack stack = createKitItem(player, spec);
            if (stack == null) {
                continue;
            }
            if (!player.getInventory().add(stack)) {
                player.drop(stack, false);
            }
            given++;
        }
        player.getInventory().setChanged();
        return given;
    }

    private ItemStack createKitItem(ServerPlayer player, ToolsSettings.KitItem spec) {
        if (ToolsSettings.MENU_ITEM_ID.equals(spec.id())) {
            ItemStack stack = menus == null ? null : menus.createTriggerStack(player);
            if (stack == null) {
                return null;
            }
            if (spec.count() > 1) {
                stack.setCount(spec.count());
            }
            return stack;
        }
        Optional<Item> item = BuiltInRegistries.ITEM.getOptional(spec.id());
        return item.map(value -> new ItemStack(value, spec.count())).orElse(null);
    }

    public long cooldownRemaining(UUID player, ToolsSettings.KitDefinition kit) {
        if (kit.cooldownSeconds() <= 0) {
            return 0;
        }
        String key = ToolsStore.key(player.toString(), kit.name());
        Long until = cooldowns.get(key);
        if (until == null) {
            return 0;
        }
        long remaining = (until - System.currentTimeMillis() + 999) / 1000;
        if (remaining <= 0) {
            cooldowns.remove(key);
            return 0;
        }
        return remaining;
    }

    public boolean openInvsee(ServerPlayer viewer, ServerPlayer target) {
        if (!settings.invseeEnabled()) {
            message(viewer, "查看背包功能已禁用");
            return false;
        }
        viewer.closeContainer();
        Container container = new InventoryViewContainer(target);
        viewer.openMenu(new SimpleMenuProvider(
                (id, inventory, player) -> new ToolsChestMenu(MenuType.GENERIC_9x5, id, inventory,
                        container, 5, settings.invseeEditable(), 36),
                Component.literal(color("查看 " + target.getGameProfile().getName() + " 的背包"))));
        return true;
    }

    public boolean openEnderchest(ServerPlayer viewer, ServerPlayer target) {
        if (!settings.enderchestEnabled()) {
            message(viewer, "查看末影箱功能已禁用");
            return false;
        }
        viewer.closeContainer();
        Container container = target.getEnderChestInventory();
        viewer.openMenu(new SimpleMenuProvider(
                (id, inventory, player) -> new ToolsChestMenu(MenuType.GENERIC_9x3, id, inventory,
                        container, 3, settings.enderchestEditable(), 27),
                Component.literal(color("查看 " + target.getGameProfile().getName() + " 的末影箱"))));
        return true;
    }

    public List<EconomyService.BalanceEntry> economyTop(int limit) {
        return ctx == null || !ctx.economy().isAvailable()
                ? List.of() : ctx.economy().top(limit);
    }

    public List<dev.pi.api.claim.ClaimProvider.ClaimCount> claimTop(int limit) {
        return ctx == null || !ctx.claims().isAvailable()
                ? List.of() : ctx.claims().top(limit);
    }

    public String formatMoney(long amount) {
        var currency = ctx == null ? null : ctx.economy().currency();
        int decimals = currency == null ? 2 : currency.decimals();
        String symbol = currency == null ? "G" : currency.symbol();
        return (decimals > 0 ? BigDecimal.valueOf(amount, decimals).toPlainString()
                : Long.toString(amount)) + " " + symbol;
    }

    public boolean canBypassMaintenance(ServerPlayer player) {
        return player.hasPermissions(2)
                || (ctx != null && ctx.permissions().has(player.getUUID(), "pi.tools.maintenance.bypass"));
    }

    public boolean maintenance() {
        return maintenance;
    }

    public String maintenanceKickMessage() {
        return color(settings.maintenanceKick());
    }

    public String motdLine1() {
        return motdLine1;
    }

    public String motdLine2() {
        return motdLine2;
    }

    public ToolsSettings settings() {
        return settings;
    }

    public boolean isEnabled() {
        return enabled;
    }

    private Path configFile() {
        return FMLPaths.CONFIGDIR.get().resolve("pi").resolve("tools.yml");
    }

    public static String duration(long seconds) {
        long days = seconds / 86_400;
        long hours = (seconds % 86_400) / 3_600;
        long minutes = (seconds % 3_600) / 60;
        long secs = seconds % 60;
        StringBuilder builder = new StringBuilder();
        if (days > 0) {
            builder.append(days).append("d");
        }
        if (hours > 0) {
            builder.append(hours).append("h");
        }
        if (minutes > 0) {
            builder.append(minutes).append("m");
        }
        if (secs > 0 || builder.isEmpty()) {
            builder.append(secs).append("s");
        }
        return builder.toString();
    }

    private static String color(String raw) {
        return raw == null ? "" : raw.replace('&', '§');
    }

    private static void message(ServerPlayer player, String text) {
        player.displayClientMessage(Component.literal(text), false);
    }
}