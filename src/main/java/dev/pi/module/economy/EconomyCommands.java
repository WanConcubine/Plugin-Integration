package dev.pi.module.economy;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.mojang.authlib.GameProfile;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public final class EconomyCommands {

    private static final int PAGE_SIZE = 10;

    private EconomyCommands() {
    }

    public static List<LiteralArgumentBuilder<CommandSourceStack>> build(EconomyModule module) {
        List<LiteralArgumentBuilder<CommandSourceStack>> commands = new ArrayList<>();
        commands.add(Commands.literal("balance")
                .executes(ctx -> balance(module, ctx.getSource(), null))
                .then(Commands.argument("player", StringArgumentType.word())
                        .suggests((ctx, builder) -> suggestPlayers(ctx.getSource(), builder))
                        .executes(ctx -> balance(module, ctx.getSource(),
                                StringArgumentType.getString(ctx, "player")))));
        commands.add(Commands.literal("pay")
                .then(Commands.argument("player", StringArgumentType.word())
                        .suggests((ctx, builder) -> suggestPlayers(ctx.getSource(), builder))
                        .then(Commands.argument("amount", StringArgumentType.word())
                                .executes(ctx -> pay(module, ctx.getSource(),
                                        StringArgumentType.getString(ctx, "player"),
                                        StringArgumentType.getString(ctx, "amount"))))));
        commands.add(Commands.literal("baltop")
                .executes(ctx -> baltop(module, ctx.getSource(), 1))
                .then(Commands.argument("page", IntegerArgumentType.integer(1))
                        .executes(ctx -> baltop(module, ctx.getSource(),
                                IntegerArgumentType.getInteger(ctx, "page")))));
        commands.add(Commands.literal("shop")
                .executes(ctx -> shop(module, ctx.getSource())));
        return commands;
    }

    public static LiteralArgumentBuilder<CommandSourceStack> piRoot(EconomyModule module) {
        return Commands.literal("economy")
                .then(Commands.literal("balance")
                        .executes(ctx -> balance(module, ctx.getSource(), null))
                        .then(Commands.argument("player", StringArgumentType.word())
                                .suggests((ctx, builder) -> suggestPlayers(ctx.getSource(), builder))
                                .executes(ctx -> balance(module, ctx.getSource(),
                                        StringArgumentType.getString(ctx, "player")))))
                .then(Commands.literal("give")
                        .then(Commands.argument("player", StringArgumentType.word())
                                .suggests((ctx, builder) -> suggestPlayers(ctx.getSource(), builder))
                                .then(Commands.argument("amount", StringArgumentType.word())
                                        .executes(ctx -> adminChange(module, ctx.getSource(),
                                                StringArgumentType.getString(ctx, "player"),
                                                StringArgumentType.getString(ctx, "amount"),
                                                Change.GIVE)))))
                .then(Commands.literal("take")
                        .then(Commands.argument("player", StringArgumentType.word())
                                .suggests((ctx, builder) -> suggestPlayers(ctx.getSource(), builder))
                                .then(Commands.argument("amount", StringArgumentType.word())
                                        .executes(ctx -> adminChange(module, ctx.getSource(),
                                                StringArgumentType.getString(ctx, "player"),
                                                StringArgumentType.getString(ctx, "amount"),
                                                Change.TAKE)))))
                .then(Commands.literal("set")
                        .then(Commands.argument("player", StringArgumentType.word())
                                .suggests((ctx, builder) -> suggestPlayers(ctx.getSource(), builder))
                                .then(Commands.argument("amount", StringArgumentType.word())
                                        .executes(ctx -> adminChange(module, ctx.getSource(),
                                                StringArgumentType.getString(ctx, "player"),
                                                StringArgumentType.getString(ctx, "amount"),
                                                Change.SET)))))
                .then(Commands.literal("pay")
                        .then(Commands.argument("from", StringArgumentType.word())
                                .suggests((ctx, builder) -> suggestPlayers(ctx.getSource(), builder))
                                .then(Commands.argument("to", StringArgumentType.word())
                                        .suggests((ctx, builder) -> suggestPlayers(ctx.getSource(), builder))
                                        .then(Commands.argument("amount", StringArgumentType.word())
                                                .executes(ctx -> adminPay(module, ctx.getSource(),
                                                        StringArgumentType.getString(ctx, "from"),
                                                        StringArgumentType.getString(ctx, "to"),
                                                        StringArgumentType.getString(ctx, "amount")))))))
                .then(Commands.literal("shop")
                        .then(Commands.literal("reload")
                                .executes(ctx -> shopReload(module, ctx.getSource()))));
    }

    private static int balance(EconomyModule module, CommandSourceStack source, String targetName) {
        if (!available(module, source)) {
            return 0;
        }
        Resolved resolved;
        if (targetName == null) {
            ServerPlayer player = source.getPlayer();
            if (player == null) {
                fail(source, module.messages().getColored("economy.console_need_player"));
                return 0;
            }
            resolved = new Resolved(player.getUUID(), player.getGameProfile().getName(), player);
        } else {
            if (!source.hasPermission(2) && (source.getPlayer() == null
                    || !source.getPlayer().getGameProfile().getName().equalsIgnoreCase(targetName))) {
                fail(source, module.messages().getColored("economy.no_permission_balance"));
                return 0;
            }
            resolved = resolve(source, targetName);
            if (resolved == null) {
                fail(source, module.messages().getColored("common.player_not_found", targetName));
                return 0;
            }
        }
        long balance = module.service().balance(resolved.uuid());
        String prefix = source.getPlayer() != null
                && source.getPlayer().getUUID().equals(resolved.uuid())
                ? module.messages().getColored("economy.balance.self")
                : module.messages().getColored("economy.balance.other", resolved.name());
        success(source, prefix + ": " + module.settings().format(balance));
        return 1;
    }

    private static int pay(EconomyModule module, CommandSourceStack source, String targetName, String rawAmount) {
        if (!available(module, source)) {
            return 0;
        }
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            fail(source, module.messages().getColored("common.player_only"));
            return 0;
        }
        Resolved target = resolveOnline(source, targetName);
        if (target == null) {
            fail(source, module.messages().getColored("common.player_offline", targetName));
            return 0;
        }
        if (target.uuid().equals(player.getUUID())) {
            fail(source, module.messages().getColored("economy.pay.self"));
            return 0;
        }
        long amount = amount(module, source, rawAmount);
        if (amount <= 0) {
            return 0;
        }
        EconomySettings settings = module.settings();
        if (amount < settings.payMin() || amount > settings.payMax()) {
            fail(source, module.messages().getColored("economy.pay.range",
                    settings.format(settings.payMin()), settings.format(settings.payMax())));
            return 0;
        }
        var result = module.service().transfer(player.getUUID(), target.uuid(), amount, "pay",
                "player:" + player.getUUID());
        if (result.status() != dev.pi.api.economy.EconomyService.Status.SUCCESS) {
            fail(source, message(module, result));
            return 0;
        }
        ServerPlayer other = target.player();
        success(source, module.messages().getColored("economy.pay.sent", target.name(), settings.format(amount)));
        if (other != null) {
            other.displayClientMessage(Component.literal(
                    module.messages().getColored("economy.pay.received",
                            player.getGameProfile().getName(), settings.format(amount))), false);
        }
        return 1;
    }

    private static int baltop(EconomyModule module, CommandSourceStack source, int page) {
        if (!available(module, source)) {
            return 0;
        }
        List<dev.pi.api.economy.EconomyService.BalanceEntry> entries = module.service().top(100);
        if (entries.isEmpty()) {
            success(source, module.messages().getColored("economy.baltop.empty"));
            return 1;
        }
        int pages = Math.max(1, (entries.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        int current = Math.max(1, Math.min(page, pages));
        success(source, module.messages().getColored("economy.baltop.header", current, pages));
        int start = (current - 1) * PAGE_SIZE;
        int end = Math.min(entries.size(), start + PAGE_SIZE);
        for (int index = start; index < end; index++) {
            var entry = entries.get(index);
            success(source, String.format("%d. %s  %s", index + 1, entry.name(),
                    module.settings().format(entry.balance())));
        }
        return 1;
    }

    private static int shop(EconomyModule module, CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            fail(source, module.messages().getColored("common.player_only"));
            return 0;
        }
        if (!available(module, source)) {
            return 0;
        }
        return module.shop() != null && module.shop().open(player) ? 1 : 0;
    }

    private static int shopReload(EconomyModule module, CommandSourceStack source) {
        ShopService shop = module.shop();
        if (shop == null) {
            fail(source, module.messages().getColored("common.module_unavailable", "economy"));
            return 0;
        }
        int count = shop.reload();
        success(source, module.messages().getColored("economy.shop.reloaded", count));
        return 1;
    }

    private static int adminChange(EconomyModule module, CommandSourceStack source, String targetName,
                                   String rawAmount, Change change) {
        if (!available(module, source)) {
            return 0;
        }
        Resolved target = resolve(source, targetName);
        if (target == null) {
            fail(source, module.messages().getColored("common.player_not_found", targetName));
            return 0;
        }
        long amount;
        try {
            amount = module.settings().parseAmount(rawAmount, change == Change.SET);
        } catch (EconomySettings.AmountException ex) {
            fail(source, module.messages().getColored(ex.key(), ex.args()));
            return 0;
        }
        var settings = module.settings();
        var service = module.service();
        var result = switch (change) {
            case GIVE -> service.deposit(target.uuid(), amount, "admin:give", "admin");
            case TAKE -> service.withdraw(target.uuid(), amount, "admin:take", "admin");
            case SET -> {
                long current = service.balance(target.uuid());
                var delta = amount - current;
                if (delta == 0) {
                    yield new dev.pi.api.economy.EconomyService.EconomyResult(
                            dev.pi.api.economy.EconomyService.Status.SUCCESS, current,
                            module.messages().getColored("economy.admin.no_change"));
                }
                yield delta > 0
                        ? service.deposit(target.uuid(), delta, "admin:set", "admin")
                        : service.withdraw(target.uuid(), -delta, "admin:set", "admin");
            }
        };
        if (result.status() != dev.pi.api.economy.EconomyService.Status.SUCCESS) {
            fail(source, message(module, result));
            return 0;
        }
        module.updateName(target.uuid(), target.name());
        success(source, module.messages().getColored("economy.admin.balance",
                target.name(), settings.format(service.balance(target.uuid()))));
        return 1;
    }

    private static int adminPay(EconomyModule module, CommandSourceStack source, String fromName,
                                String toName, String rawAmount) {
        if (!available(module, source)) {
            return 0;
        }
        Resolved from = resolve(source, fromName);
        Resolved to = resolve(source, toName);
        if (from == null || to == null) {
            fail(source, module.messages().getColored("common.player_not_found",
                from == null ? fromName : toName));
            return 0;
        }
        long amount = amount(module, source, rawAmount);
        if (amount <= 0) {
            return 0;
        }
        var result = module.service().transfer(from.uuid(), to.uuid(), amount, "admin:pay", "admin");
        if (result.status() != dev.pi.api.economy.EconomyService.Status.SUCCESS) {
            fail(source, message(module, result));
            return 0;
        }
        module.updateName(from.uuid(), from.name());
        module.updateName(to.uuid(), to.name());
        success(source, module.messages().getColored("economy.admin.paid",
                from.name(), module.settings().format(amount), to.name()));
        return 1;
    }

    private static boolean available(EconomyModule module, CommandSourceStack source) {
        if (module.service() == null || !module.service().isAvailable()) {
            fail(source, module.messages().getColored("common.module_unavailable", "economy"));
            return false;
        }
        return true;
    }

    private static long amount(EconomyModule module, CommandSourceStack source, String raw) {
        try {
            return module.settings().parseAmount(raw);
        } catch (EconomySettings.AmountException ex) {
            fail(source, module.messages().getColored(ex.key(), ex.args()));
            return -1;
        }
    }

    private static String message(EconomyModule module,
                                  dev.pi.api.economy.EconomyService.EconomyResult result) {
        return switch (result.status()) {
            case SUCCESS -> module.messages().getColored("economy.status.success");
            case INSUFFICIENT_FUNDS -> module.messages().getColored("economy.status.insufficient");
            case ACCOUNT_MISSING -> module.messages().getColored("economy.status.account_missing");
            case UNAVAILABLE -> module.messages().getColored("economy.status.unavailable");
            case REJECTED, ERROR -> result.message() == null
                    ? module.messages().getColored("common.request_failed") : result.message();
        };
    }

    private static Resolved resolve(CommandSourceStack source, String name) {
        ServerPlayer online = source.getServer().getPlayerList().getPlayerByName(name);
        if (online != null) {
            return new Resolved(online.getUUID(), online.getGameProfile().getName(), online);
        }
        var cache = source.getServer().getProfileCache();
        if (cache != null) {
            Optional<GameProfile> profile = cache.get(name);
            if (profile.isPresent() && profile.get().getId() != null) {
                return new Resolved(profile.get().getId(), profile.get().getName(), null);
            }
        }
        return null;
    }

    private static Resolved resolveOnline(CommandSourceStack source, String name) {
        ServerPlayer online = source.getServer().getPlayerList().getPlayerByName(name);
        return online == null ? null
                : new Resolved(online.getUUID(), online.getGameProfile().getName(), online);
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

    private record Resolved(UUID uuid, String name, ServerPlayer player) {
    }

    private enum Change {
        GIVE,
        TAKE,
        SET
    }
}