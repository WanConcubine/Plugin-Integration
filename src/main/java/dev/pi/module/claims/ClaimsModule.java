package dev.pi.module.claims;

import dev.pi.api.claim.ClaimProviderRegistry;
import dev.pi.api.economy.EconomyService;
import dev.pi.api.module.ModuleContext;
import dev.pi.api.module.PiModule;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

public final class ClaimsModule implements PiModule {

    private final ClaimProviderRegistry registry;

    private volatile ModuleContext ctx;
    private volatile ClaimsSettings settings;
    private volatile ClaimsStore store;
    private volatile ClaimsService service;
    private volatile ClaimsListener listener;
    private volatile boolean enabled;

    public ClaimsModule(ClaimProviderRegistry registry) {
        this.registry = registry;
    }

    @Override
    public String id() {
        return "claims";
    }

    public dev.pi.api.message.MessageService messages() {
        return ctx.messages();
    }

    @Override
    public void onRegister(ModuleContext ctx) {
        this.ctx = ctx;
        this.settings = ClaimsSettings.from(ctx.config());
        this.store = new ClaimsStore(ctx.storage().namespace("claims"));
        for (var command : ClaimsCommands.build(this)) {
            ctx.commands().register(this, command, Set.of());
        }
        ctx.commands().registerSubcommand(this, "pi", ClaimsCommands.piRoot(this));
    }

    @Override
    public void onEnable(ModuleContext ctx) {
        this.ctx = ctx;
        this.settings = ClaimsSettings.from(ctx.config());
        this.store = new ClaimsStore(ctx.storage().namespace("claims"));
        try {
            store.init().join();
        } catch (RuntimeException ex) {
            ctx.logger().error("claims storage init failed", ex);
            throw ex;
        }
        if (!settings.provider().equals("auto") && !settings.provider().equals("internal")) {
            ctx.logger().warn("claims provider '{}' is not available in v1; using internal", settings.provider());
        }
        this.service = new ClaimsService(settings, store, ctx.logger());
        service.load(store.loadClaims(), store.loadTrust());
        service.setEnabled(true);
        registry.install(service);
        listener = new ClaimsListener(this);
        ctx.events().register(this, listener);
        enabled = true;
        ctx.logger().info("claims enabled (provider=internal, max={}, cost={})",
                settings.maxClaims(), formatMoney(settings.claimCost()));
    }

    @Override
    public void reloadConfig(ModuleContext ctx) {
        this.settings = ClaimsSettings.from(ctx.config());
        if (service != null) {
            service.updateSettings(settings);
        }
        ctx.logger().info("claims config reloaded (max={}, cost={}, flags build={} pvp={})",
                settings.maxClaims(), formatMoney(settings.claimCost()),
                settings.defaultFlags().get("build"), settings.defaultFlags().get("pvp"));
    }

    @Override
    public void onDisable(ModuleContext ctx) {
        enabled = false;
        if (service != null) {
            service.setEnabled(false);
            registry.uninstall(service);
            service.clear();
        }
        if (listener != null) {
            ctx.events().unregisterAll(this);
            listener = null;
        }
    }

    public Outcome createClaim(ServerPlayer player) {
        if (!enabled || service == null) {
            return new Outcome(false, msg("common.module_unavailable", "claims"));
        }
        ChunkPos chunk = player.chunkPosition();
        String world = player.serverLevel().dimension().location().toString();
        if (service.claim(world, chunk.x, chunk.z).isPresent()) {
            return new Outcome(false, msg("claims.already_claimed"));
        }
        if (service.count(player.getUUID()) >= settings.maxClaims()) {
            return new Outcome(false, msg("claims.limit_reached", settings.maxClaims()));
        }
        long cost = settings.claimCost();
        boolean charged = false;
        if (cost > 0) {
            if (ctx == null || !ctx.economy().isAvailable()) {
                return new Outcome(false, msg("claims.economy_unavailable"));
            }
            EconomyService.EconomyResult result = ctx.economy().withdraw(
                    player.getUUID(), cost, "claim", world + ":" + chunk.x + ":" + chunk.z);
            if (result.status() != EconomyService.Status.SUCCESS) {
                return new Outcome(false, msg("claims.cost_insufficient", formatMoney(cost)));
            }
            charged = true;
        }
        ClaimsService.CreateResult result = service.create(
                player.getUUID(), world, chunk.x, chunk.z);
        if (result == ClaimsService.CreateResult.SUCCESS) {
            return new Outcome(true, msg("claims.created", chunk.x, chunk.z,
                    cost > 0 ? msg("claims.created_with_cost", formatMoney(cost)) : ""));
        }
        if (charged) {
            ctx.economy().deposit(player.getUUID(), cost, "claim:refund",
                    world + ":" + chunk.x + ":" + chunk.z);
        }
        return switch (result) {
            case ALREADY_CLAIMED -> new Outcome(false, msg("claims.already_claimed"));
            case LIMIT_REACHED -> new Outcome(false, msg("claims.limit_reached", settings.maxClaims()));
            default -> new Outcome(false, msg("claims.create_failed"));
        };
    }

    private String msg(String key, Object... args) {
        ModuleContext current = ctx;
        return current == null ? key : current.messages().getColored(key, args);
    }

    public String formatMoney(long amount) {
        if (ctx == null) {
            return Long.toString(amount);
        }
        var currency = ctx.economy().currency();
        return (currency.decimals() > 0
                ? BigDecimal.valueOf(amount, currency.decimals()).toPlainString()
                : Long.toString(amount)) + " " + currency.symbol();
    }

    public ClaimsSettings settings() {
        return settings;
    }

    public ClaimsService service() {
        return service;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public record Outcome(boolean success, String message) {
    }
}