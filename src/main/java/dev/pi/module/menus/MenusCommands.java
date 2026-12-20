package dev.pi.module.menus;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

public final class MenusCommands {

    private MenusCommands() {
    }

    public static LiteralArgumentBuilder<CommandSourceStack> piRoot(MenusModule module) {
        return Commands.literal("menu")
                .then(Commands.literal("open")
                        .then(Commands.argument("id", StringArgumentType.word())
                                .suggests((ctx, builder) -> {
                                    module.menuIds().forEach(builder::suggest);
                                    return builder.buildFuture();
                                })
                                .executes(ctx -> open(module, ctx.getSource(),
                                        StringArgumentType.getString(ctx, "id"), null))
                                .then(Commands.argument("player", StringArgumentType.word())
                                        .suggests((ctx, builder) -> {
                                            ctx.getSource().getServer().getPlayerList().getPlayers()
                                                    .forEach(p -> builder.suggest(p.getGameProfile().getName()));
                                            return builder.buildFuture();
                                        })
                                        .executes(ctx -> open(module, ctx.getSource(),
                                                StringArgumentType.getString(ctx, "id"),
                                                StringArgumentType.getString(ctx, "player"))))))
                .then(Commands.literal("reload")
                        .executes(ctx -> reload(module, ctx.getSource())));
    }

    public static LiteralArgumentBuilder<CommandSourceStack> aliasRoot(MenusModule module) {
        return Commands.literal("menu")
                .then(Commands.literal("item")
                        .executes(ctx -> giveItem(module, ctx.getSource())))
                .then(Commands.argument("id", StringArgumentType.word())
                        .suggests((ctx, builder) -> {
                            module.menuIds().forEach(builder::suggest);
                            return builder.buildFuture();
                        })
                        .executes(ctx -> open(module, ctx.getSource(),
                                StringArgumentType.getString(ctx, "id"), null)));
    }

    private static int giveItem(MenusModule module, CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendFailure(Component.literal("该命令需要玩家执行"));
            return 0;
        }
        return module.giveMenuItem(player) ? 1 : 0;
    }

    private static int open(MenusModule module, CommandSourceStack source, String id, String targetName) {
        ServerPlayer target = targetName == null
                ? source.getPlayer()
                : source.getServer().getPlayerList().getPlayerByName(targetName);
        if (target == null) {
            source.sendFailure(Component.literal(targetName == null
                    ? "该命令需要玩家执行"
                    : "玩家不在线: " + targetName));
            return 0;
        }
        return module.openMenu(target, id, "command") ? 1 : 0;
    }

    private static int reload(MenusModule module, CommandSourceStack source) {
        int count = module.reload();
        source.sendSuccess(() -> Component.literal("已重载 " + count + " 个菜单"), true);
        return 1;
    }
}