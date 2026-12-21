package dev.pi.module.tools;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.concurrent.CompletableFuture;

public final class ToolsCommands {

    private ToolsCommands() {
    }

    public static LiteralArgumentBuilder<CommandSourceStack> kitRoot(ToolsModule module) {
        return Commands.literal("kit")
                .then(Commands.argument("name", StringArgumentType.word())
                        .suggests((ctx, builder) -> suggestKits(module, builder))
                        .executes(ctx -> claimKit(module, ctx.getSource(),
                                StringArgumentType.getString(ctx, "name"))));
    }

    public static LiteralArgumentBuilder<CommandSourceStack> piRoot(ToolsModule module) {
        return Commands.literal("tools")
                .then(Commands.literal("motd")
                        .executes(ctx -> motd(module, ctx.getSource()))
                        .then(Commands.literal("set")
                                .then(Commands.argument("line1", StringArgumentType.string())
                                        .executes(ctx -> setMotd(module, ctx.getSource(),
                                                StringArgumentType.getString(ctx, "line1"),
                                                module.motdLine2()))
                                        .then(Commands.argument("line2", StringArgumentType.string())
                                                .executes(ctx -> setMotd(module, ctx.getSource(),
                                                        StringArgumentType.getString(ctx, "line1"),
                                                        StringArgumentType.getString(ctx, "line2")))))))
                .then(Commands.literal("maintenance")
                        .executes(ctx -> maintenanceShow(module, ctx.getSource()))
                        .then(Commands.literal("on")
                                .executes(ctx -> maintenance(module, ctx.getSource(), true)))
                        .then(Commands.literal("off")
                                .executes(ctx -> maintenance(module, ctx.getSource(), false))))
                .then(Commands.literal("invsee")
                        .then(Commands.argument("player", StringArgumentType.word())
                                .suggests((ctx, builder) -> suggestPlayers(ctx.getSource(), builder))
                                .executes(ctx -> invsee(module, ctx.getSource(),
                                        StringArgumentType.getString(ctx, "player")))))
                .then(Commands.literal("enderchest")
                        .then(Commands.argument("player", StringArgumentType.word())
                                .suggests((ctx, builder) -> suggestPlayers(ctx.getSource(), builder))
                                .executes(ctx -> enderchest(module, ctx.getSource(),
                                        StringArgumentType.getString(ctx, "player")))))
                .then(Commands.literal("kit")
                        .then(Commands.literal("list")
                                .executes(ctx -> kitList(module, ctx.getSource())))
                        .then(Commands.literal("give")
                                .then(Commands.argument("kit", StringArgumentType.word())
                                        .suggests((ctx, builder) -> suggestKits(module, builder))
                                        .executes(ctx -> kitGive(module, ctx.getSource(),
                                                StringArgumentType.getString(ctx, "kit"), null))
                                        .then(Commands.argument("player", StringArgumentType.word())
                                                .suggests((ctx, builder) -> suggestPlayers(ctx.getSource(), builder))
                                                .executes(ctx -> kitGive(module, ctx.getSource(),
                                                        StringArgumentType.getString(ctx, "kit"),
                                                        StringArgumentType.getString(ctx, "player")))))))
                .then(Commands.literal("top")
                        .then(Commands.literal("economy")
                                .executes(ctx -> economyTop(module, ctx.getSource(), 1))
                                .then(Commands.argument("page", IntegerArgumentType.integer(1))
                                        .executes(ctx -> economyTop(module, ctx.getSource(),
                                                IntegerArgumentType.getInteger(ctx, "page")))))
                        .then(Commands.literal("claim")
                                .executes(ctx -> claimTop(module, ctx.getSource(), 1))
                                .then(Commands.argument("page", IntegerArgumentType.integer(1))
                                        .executes(ctx -> claimTop(module, ctx.getSource(),
                                                IntegerArgumentType.getInteger(ctx, "page"))))));
    }

    private static int claimKit(ToolsModule module, CommandSourceStack source, String rawName) {
        if (!enabled(module, source)) {
            return 0;
        }
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            fail(source, module.messages().getColored("common.player_only"));
            return 0;
        }
        ToolsSettings.KitDefinition kit = module.settings().kits().get(rawName.toLowerCase());
        if (kit == null) {
            fail(source, module.messages().getColored("tools.kits.no_kit", rawName));
            return 0;
        }
        return module.claimKit(player, kit) ? 1 : 0;
    }

    private static int motd(ToolsModule module, CommandSourceStack source) {
        success(source, "MOTD line1: " + module.motdLine1());
        success(source, "MOTD line2: " + module.motdLine2());
        success(source, module.messages().getColored("tools.motd.usage"));
        return 1;
    }

    private static int setMotd(ToolsModule module, CommandSourceStack source, String line1, String line2) {
        if (!enabled(module, source)) {
            return 0;
        }
        module.setMotd(line1, line2);
        success(source, module.messages().getColored("tools.motd.updated"));
        return 1;
    }

    private static int maintenanceShow(ToolsModule module, CommandSourceStack source) {
        success(source, module.messages().getColored("tools.maintenance.show",
                module.messages().getColored(module.maintenance() ? "tools.state.on" : "tools.state.off")));
        return 1;
    }

    private static int maintenance(ToolsModule module, CommandSourceStack source, boolean enabled) {
        if (!enabled(module, source)) {
            return 0;
        }
        module.setMaintenance(enabled);
        success(source, module.messages().getColored(enabled ? "tools.maintenance.set_on" : "tools.maintenance.set_off"));
        return 1;
    }

    private static int invsee(ToolsModule module, CommandSourceStack source, String targetName) {
        if (!enabled(module, source)) {
            return 0;
        }
        ServerPlayer viewer = source.getPlayer();
        if (viewer == null) {
            fail(source, module.messages().getColored("common.player_only"));
            return 0;
        }
        ServerPlayer target = source.getServer().getPlayerList().getPlayerByName(targetName);
        if (target == null) {
            fail(source, module.messages().getColored("common.player_offline", targetName));
            return 0;
        }
        return module.openInvsee(viewer, target) ? 1 : 0;
    }

    private static int enderchest(ToolsModule module, CommandSourceStack source, String targetName) {
        if (!enabled(module, source)) {
            return 0;
        }
        ServerPlayer viewer = source.getPlayer();
        if (viewer == null) {
            fail(source, module.messages().getColored("common.player_only"));
            return 0;
        }
        ServerPlayer target = source.getServer().getPlayerList().getPlayerByName(targetName);
        if (target == null) {
            fail(source, module.messages().getColored("common.player_offline", targetName));
            return 0;
        }
        return module.openEnderchest(viewer, target) ? 1 : 0;
    }

    private static int kitList(ToolsModule module, CommandSourceStack source) {
        if (!enabled(module, source)) {
            return 0;
        }
        if (module.settings().kits().isEmpty()) {
            success(source, module.messages().getColored("tools.kits.none"));
            return 1;
        }
        for (ToolsSettings.KitDefinition kit : module.settings().kits().values()) {
            String cooldown = kit.cooldownSeconds() <= 0
                    ? module.messages().getColored("tools.kits.cooldown.none")
                    : ToolsModule.duration(kit.cooldownSeconds());
            String permission = kit.permission() == null || kit.permission().isBlank()
                    ? module.messages().getColored("tools.kits.cooldown.none") : kit.permission();
            success(source, module.messages().getColored("tools.kits.list_entry",
                    kit.name(), cooldown, permission, kit.items().size()));
        }
        return 1;
    }

    private static int kitGive(ToolsModule module, CommandSourceStack source, String rawKit, String targetName) {
        if (!enabled(module, source)) {
            return 0;
        }
        ToolsSettings.KitDefinition kit = module.settings().kits().get(rawKit.toLowerCase());
        if (kit == null) {
            fail(source, module.messages().getColored("tools.kits.no_kit", rawKit));
            return 0;
        }
        ServerPlayer target;
        if (targetName == null) {
            target = source.getPlayer();
        } else {
            target = source.getServer().getPlayerList().getPlayerByName(targetName);
        }
        if (target == null) {
            fail(source, targetName == null
                ? module.messages().getColored("tools.player_only_or_target")
                : module.messages().getColored("common.player_offline", targetName));
            return 0;
        }
        return module.adminGive(target, kit) ? 1 : 0;
    }

    private static int economyTop(ToolsModule module, CommandSourceStack source, int page) {
        if (!enabled(module, source)) {
            return 0;
        }
        List<dev.pi.api.economy.EconomyService.BalanceEntry> entries = module.economyTop(100);
        if (entries.isEmpty()) {
            fail(source, module.messages().getColored("tools.economy_top.unavailable"));
            return 0;
        }
        int pageSize = module.settings().leaderboardPageSize();
        int pages = Math.max(1, (entries.size() + pageSize - 1) / pageSize);
        int current = Math.max(1, Math.min(page, pages));
        success(source, module.messages().getColored("tools.economy_top.header", current, pages));
        int start = (current - 1) * pageSize;
        int end = Math.min(entries.size(), start + pageSize);
        for (int index = start; index < end; index++) {
            var entry = entries.get(index);
            success(source, String.format("%d. %s  %s", index + 1, entry.name(),
                    module.formatMoney(entry.balance())));
        }
        return 1;
    }

    private static int claimTop(ToolsModule module, CommandSourceStack source, int page) {
        List<dev.pi.api.claim.ClaimProvider.ClaimCount> entries = module.claimTop(100);
        if (entries.isEmpty()) {
            fail(source, module.messages().getColored("tools.claims_top.unavailable"));
            return 0;
        }
        int pageSize = module.settings().leaderboardPageSize();
        int pages = Math.max(1, (entries.size() + pageSize - 1) / pageSize);
        int current = Math.max(1, Math.min(page, pages));
        success(source, module.messages().getColored("tools.claims_top.header", current, pages));
        int start = (current - 1) * pageSize;
        int end = Math.min(entries.size(), start + pageSize);
        for (int index = start; index < end; index++) {
            var entry = entries.get(index);
            success(source, module.messages().getColored("tools.claims_top.line",
                    index + 1, ownerName(source, entry.owner()), entry.claims()));
        }
        return 1;
    }

    private static String ownerName(CommandSourceStack source, java.util.UUID owner) {
        ServerPlayer online = source.getServer().getPlayerList().getPlayer(owner);
        if (online != null) {
            return online.getGameProfile().getName();
        }
        var cache = source.getServer().getProfileCache();
        return cache == null ? owner.toString()
                : cache.get(owner).map(profile -> profile.getName() == null
                        ? owner.toString() : profile.getName()).orElse(owner.toString());
    }

    private static boolean enabled(ToolsModule module, CommandSourceStack source) {
        if (!module.isEnabled()) {
            fail(source, module.messages().getColored("common.module_unavailable", "tools"));
            return false;
        }
        return true;
    }

    private static CompletableFuture<Suggestions> suggestKits(ToolsModule module, SuggestionsBuilder builder) {
        module.settings().kits().keySet().forEach(builder::suggest);
        return builder.buildFuture();
    }

    private static CompletableFuture<Suggestions> suggestPlayers(CommandSourceStack source,
                                                                SuggestionsBuilder builder) {
        source.getServer().getPlayerList().getPlayers()
                .forEach(player -> builder.suggest(player.getGameProfile().getName()));
        return builder.buildFuture();
    }

    private static void success(CommandSourceStack source, String text) {
        source.sendSuccess(() -> Component.literal(text), false);
    }

    private static void fail(CommandSourceStack source, String text) {
        source.sendFailure(Component.literal(text));
    }
}