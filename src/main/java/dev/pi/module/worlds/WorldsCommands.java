package dev.pi.module.worlds;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

public final class WorldsCommands {

    private WorldsCommands() {
    }

    public static LiteralArgumentBuilder<CommandSourceStack> piRoot(WorldsModule module) {
        return Commands.literal("worlds")
                .then(Commands.literal("list")
                        .executes(ctx -> list(module, ctx.getSource())))
                .then(Commands.literal("info")
                        .then(Commands.argument("dimension", ResourceLocationArgument.id())
                                .suggests((ctx, builder) -> suggestDimensions(ctx.getSource(), builder))
                                .executes(ctx -> info(module, ctx.getSource(),
                                        ResourceLocationArgument.getId(ctx, "dimension").toString()))))
                .then(Commands.literal("rules")
                        .then(Commands.argument("dimension", ResourceLocationArgument.id())
                                .suggests((ctx, builder) -> suggestDimensions(ctx.getSource(), builder))
                                .executes(ctx -> rulesList(module, ctx.getSource(),
                                        ResourceLocationArgument.getId(ctx, "dimension").toString()))
                                .then(Commands.literal("list")
                                        .executes(ctx -> rulesList(module, ctx.getSource(),
                                                ResourceLocationArgument.getId(ctx, "dimension").toString())))
                                .then(Commands.literal("set")
                                        .then(Commands.argument("rule", StringArgumentType.word())
                                                .suggests((ctx, builder) -> suggestRules(builder))
                                                .then(Commands.argument("value", StringArgumentType.word())
                                                        .executes(ctx -> rulesSet(module, ctx.getSource(),
                                                                ResourceLocationArgument.getId(ctx, "dimension").toString(),
                                                                StringArgumentType.getString(ctx, "rule"),
                                                                StringArgumentType.getString(ctx, "value"))))))
                                .then(Commands.literal("reset")
                                        .executes(ctx -> rulesReset(module, ctx.getSource(),
                                                ResourceLocationArgument.getId(ctx, "dimension").toString(), null))
                                        .then(Commands.argument("rule", StringArgumentType.word())
                                                .suggests((ctx, builder) -> suggestRules(builder))
                                                .executes(ctx -> rulesReset(module, ctx.getSource(),
                                                        ResourceLocationArgument.getId(ctx, "dimension").toString(),
                                                        StringArgumentType.getString(ctx, "rule")))))))
                .then(Commands.literal("reload")
                        .executes(ctx -> reload(module, ctx.getSource())));
    }

    private static int list(WorldsModule module, CommandSourceStack source) {
        if (!enabled(module, source)) {
            return 0;
        }
        success(source, module.messages().getColored("worlds.rules_header"));
        for (ServerLevel level : source.getServer().getAllLevels()) {
            String key = level.dimension().location().toString();
            int overrides = module.config().rules(key).size();
            success(source, overrides == 0
                    ? module.messages().getColored("worlds.list.entry", key)
                    : module.messages().getColored("worlds.list.entry_overrides", key, overrides));
        }
        return 1;
    }

    private static int info(WorldsModule module, CommandSourceStack source, String dimension) {
        if (!enabled(module, source)) {
            return 0;
        }
        var key = module.key(dimension);
        if (key == null) {
            fail(source, module.messages().getColored("worlds.unknown_dimension", dimension));
            return 0;
        }
        ServerLevel level = source.getServer().getLevel(key);
        success(source, module.messages().getColored("worlds.info.dimension", key.location()));
        success(source, module.messages().getColored("worlds.info.state",
                module.messages().getColored(level != null ? "worlds.state.loaded" : "worlds.state.unloaded")));
        Map<String, String> overrides = module.config().rules(key.location().toString());
        success(source, module.messages().getColored("worlds.info.overrides",
                overrides.isEmpty() ? module.messages().getColored("worlds.none") : overrides.toString()));
        return 1;
    }

    private static int rulesList(WorldsModule module, CommandSourceStack source, String dimension) {
        if (!enabled(module, source)) {
            return 0;
        }
        var key = module.key(dimension);
        if (key == null) {
            fail(source, module.messages().getColored("worlds.unknown_dimension", dimension));
            return 0;
        }
        List<WorldRulesService.RuleView> rows = WorldRulesService.list(source.getServer(), key);
        success(source, module.messages().getColored("worlds.rules.title", key.location()));
        int shown = 0;
        for (WorldRulesService.RuleView row : rows) {
            if (!row.override().isEmpty() || !row.global().equals(row.effective())) {
                success(source, row.name() + " global=" + row.global()
                        + (row.override().isEmpty() ? "" : " override=" + row.override())
                        + " effective=" + row.effective());
                shown++;
            }
        }
        if (shown == 0) {
            success(source, module.messages().getColored("worlds.rules.no_overrides"));
        }
        return 1;
    }

    private static int rulesSet(WorldsModule module, CommandSourceStack source, String dimension,
                                String rule, String value) {
        if (!enabled(module, source)) {
            return 0;
        }
        var key = module.key(dimension);
        if (key == null) {
            fail(source, module.messages().getColored("worlds.unknown_dimension", dimension));
            return 0;
        }
        var actor = source.getPlayer() == null ? null : source.getPlayer().getUUID();
        if (!module.setRule(dimension, rule, value, actor)) {
            fail(source, module.messages().getColored("worlds.rules.invalid", rule, value));
            return 0;
        }
        success(source, module.messages().getColored("worlds.rules.set", key.location(), rule, value));
        return 1;
    }

    private static int rulesReset(WorldsModule module, CommandSourceStack source, String dimension, String rule) {
        if (!enabled(module, source)) {
            return 0;
        }
        var key = module.key(dimension);
        if (key == null) {
            fail(source, module.messages().getColored("worlds.unknown_dimension", dimension));
            return 0;
        }
        var actor = source.getPlayer() == null ? null : source.getPlayer().getUUID();
        module.resetRule(dimension, rule, actor);
        success(source, rule == null
                ? module.messages().getColored("worlds.rules.reset_all", key.location())
                : module.messages().getColored("worlds.rules.reset_one", key.location(), rule));
        return 1;
    }

    private static int reload(WorldsModule module, CommandSourceStack source) {
        module.reload();
        success(source, module.messages().getColored("worlds.reloaded"));
        return 1;
    }

    private static boolean enabled(WorldsModule module, CommandSourceStack source) {
        if (!module.isEnabled()) {
            fail(source, module.messages().getColored("common.module_unavailable", "worlds"));
            return false;
        }
        return true;
    }

    private static CompletableFuture<Suggestions> suggestDimensions(CommandSourceStack source,
                                                                    SuggestionsBuilder builder) {
        source.getServer().getAllLevels()
                .forEach(level -> builder.suggest(level.dimension().location().toString()));
        return builder.buildFuture();
    }

    private static CompletableFuture<Suggestions> suggestRules(SuggestionsBuilder builder) {
        WorldRulesService.ruleNames().forEach(name -> builder.suggest(name.toLowerCase(Locale.ROOT)));
        builder.suggest("true");
        builder.suggest("false");
        return builder.buildFuture();
    }

    private static void success(CommandSourceStack source, String text) {
        source.sendSuccess(() -> Component.literal(text), false);
    }

    private static void fail(CommandSourceStack source, String text) {
        source.sendFailure(Component.literal(text));
    }
}