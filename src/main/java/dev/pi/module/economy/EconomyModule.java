package dev.pi.module.economy;

import dev.pi.api.economy.EconomyServiceRegistry;
import dev.pi.api.module.ModuleContext;
import dev.pi.api.module.PiModule;
import dev.pi.api.storage.AsyncWrites;
import net.minecraft.server.level.ServerPlayer;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

public final class EconomyModule implements PiModule {

    private final EconomyServiceRegistry registry;

    private volatile ModuleContext ctx;
    private volatile EconomySettings settings;
    private volatile EconomyStore store;
    private volatile VirtualEconomyService service;
    private volatile EconomyListener listener;
    private volatile ShopService shop;

    public EconomyModule(EconomyServiceRegistry registry) {
        this.registry = registry;
    }

    @Override
    public String id() {
        return "economy";
    }

    public dev.pi.api.message.MessageService messages() {
        return ctx.messages();
    }

    @Override
    public void onRegister(ModuleContext ctx) {
        this.ctx = ctx;
        this.settings = EconomySettings.from(ctx.config(), ctx.messages());
        this.store = new EconomyStore(ctx.storage().namespace("economy"), ctx.messages());
        this.service = new VirtualEconomyService(settings, store, ctx.messages());
        for (var command : EconomyCommands.build(this)) {
            ctx.commands().register(this, command, Set.of());
        }
        ctx.commands().registerSubcommand(this, "pi", EconomyCommands.piRoot(this));
    }

    @Override
    public void onEnable(ModuleContext ctx) {
        this.ctx = ctx;
        this.settings = EconomySettings.from(ctx.config(), ctx.messages());
        this.store = new EconomyStore(ctx.storage().namespace("economy"), ctx.messages());
        this.service = new VirtualEconomyService(settings, store, ctx.messages());
        if (!settings.provider().equals("auto") && !settings.provider().equals("virtual")) {
            ctx.logger().warn("economy provider '{}' is not available in v1; using virtual", settings.provider());
        }
        try {
            store.init().join();
        } catch (RuntimeException ex) {
            ctx.logger().error("economy storage init failed", ex);
            throw ex;
        }
        service.setEnabled(true);
        registry.install(service);
        shop = new ShopService(this);
        shop.reload();
        listener = new EconomyListener(this);
        ctx.events().register(this, listener);
        ctx.logger().info("economy enabled (provider=virtual, starting={}, decimals={}, pay={}..{})",
                settings.format(settings.startingBalance()), settings.decimals(),
                settings.format(settings.payMin()), settings.format(settings.payMax()));
    }

    @Override
    public void reloadConfig(ModuleContext ctx) {
        EconomySettings newSettings = EconomySettings.from(ctx.config(), ctx.messages());
        VirtualEconomyService old = service;
        VirtualEconomyService replacement = new VirtualEconomyService(newSettings, store, ctx.messages());
        replacement.setEnabled(true);
        registry.install(replacement);
        if (old != null) {
            old.setEnabled(false);
            registry.uninstall(old);
        }
        this.settings = newSettings;
        this.service = replacement;
        if (shop != null) {
            shop.reload();
        }
        ctx.logger().info("economy config reloaded (starting={}, decimals={}, pay={}..{})",
                newSettings.format(newSettings.startingBalance()), newSettings.decimals(),
                newSettings.format(newSettings.payMin()), newSettings.format(newSettings.payMax()));
    }

    @Override
    public void onDisable(ModuleContext ctx) {
        if (service != null) {
            service.setEnabled(false);
            registry.uninstall(service);
        }
        if (listener != null) {
            ctx.events().unregisterAll(this);
            listener = null;
        }
        if (shop != null) {
            shop.clear();
            shop = null;
        }
    }

    public void ensureAccount(ServerPlayer player) {
        EconomyStore current = store;
        EconomySettings currentSettings = settings;
        if (current == null || currentSettings == null || player == null) {
            return;
        }
        UUID account = player.getUUID();
        String name = player.getGameProfile().getName();
        long starting = currentSettings.startingBalance();
        persist("account init", () -> current.ensureAccount(account, name, starting));
    }

    public void clearPlayerState(UUID player) {
        ShopService current = shop;
        if (current != null) {
            current.clearPlayer(player);
        }
    }

    public void updateName(UUID account, String name) {
        EconomyStore current = store;
        if (current != null) {
            persist("account name update", () -> current.updateName(account, name));
        }
    }

    private void persist(String description, Supplier<CompletableFuture<Void>> write) {
        ModuleContext current = ctx;
        AsyncWrites.submit(current == null ? null : current.logger(), description, write);
    }

    public EconomySettings settings() {
        return settings;
    }

    public VirtualEconomyService service() {
        return service;
    }

    public ShopService shop() {
        return shop;
    }
}