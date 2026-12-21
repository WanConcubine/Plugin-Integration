package dev.pi.module.placeholders;

import dev.pi.api.module.ModuleContext;
import dev.pi.api.module.PiModule;
import dev.pi.api.placeholder.PlaceholderService.PlaceholderSettings;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

public final class PlaceholdersModule implements PiModule {

    private volatile boolean enabled;

    @Override
    public String id() {
        return "placeholders";
    }

    @Override
    public void onRegister(ModuleContext ctx) {
        ctx.commands().registerSubcommand(this, "pi", PlaceholderCommands.build(ctx, this));
    }

    @Override
    public void onEnable(ModuleContext ctx) {
        PlaceholderSettings settings = apply(ctx);
        enabled = true;
        ctx.logger().info("placeholders enabled (cache_ticks={}, max_recursion={}, unknown=\"{}\")",
                settings.cacheTicks(), settings.maxRecursion(), settings.unknown());
    }

    @Override
    public void reloadConfig(ModuleContext ctx) {
        if (!enabled) {
            return;
        }
        PlaceholderSettings settings = apply(ctx);
        ctx.logger().info("placeholders config reloaded (cache_ticks={}, max_recursion={}, unknown=\"{}\")",
                settings.cacheTicks(), settings.maxRecursion(), settings.unknown());
    }

    private PlaceholderSettings apply(ModuleContext ctx) {
        Map<String, String> worldNames = new LinkedHashMap<>();
        if (ctx.config().raw().get("world_names") instanceof Map<?, ?> raw) {
            for (Map.Entry<?, ?> entry : raw.entrySet()) {
                if (entry.getKey() != null && entry.getValue() != null) {
                    worldNames.put(String.valueOf(entry.getKey()).toLowerCase(),
                            String.valueOf(entry.getValue()));
                }
            }
        }
        PlaceholderSettings settings = new PlaceholderSettings(
                ctx.config().getInt("cache_ticks", 1),
                ctx.config().getInt("max_recursion", 8),
                ctx.config().getInt("max_length", 256),
                ctx.config().getString("unknown", ""),
                worldNames
        );
        ctx.placeholders().unregisterAll(this);
        ctx.placeholders().configure(settings);
        ctx.placeholders().register("pi", "economy_balance", context -> {
            if (context.player() == null || !ctx.economy().isAvailable()) {
                return settings.unknown();
            }
            long balance = ctx.economy().balance(context.player());
            var currency = ctx.economy().currency();
            return currency.decimals() > 0
                    ? BigDecimal.valueOf(balance, currency.decimals()).toPlainString()
                    : Long.toString(balance);
        }, this);
        ctx.placeholders().register("pi", "claims_count", context -> {
            if (context.player() == null || !ctx.claims().isAvailable()) {
                return settings.unknown();
            }
            return Integer.toString(ctx.claims().count(context.player()));
        }, this);
        return settings;
    }

    @Override
    public void onDisable(ModuleContext ctx) {
        enabled = false;
        ctx.placeholders().unregisterAll(this);
    }

    public boolean isEnabled() {
        return enabled;
    }
}