package dev.pi.module.placeholders;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.pi.api.module.ModuleContext;
import dev.pi.api.placeholder.PlaceholderService.PlaceholderContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

public final class PlaceholderCommands {

    private PlaceholderCommands() {
    }

    public static LiteralArgumentBuilder<CommandSourceStack> build(ModuleContext ctx, PlaceholdersModule module) {
        return Commands.literal("placeholders")
                .then(Commands.literal("list")
                        .executes(command -> list(ctx, module, command.getSource())))
                .then(Commands.literal("parse")
                        .then(Commands.argument("template", StringArgumentType.string())
                                .executes(command -> parse(ctx, module, command.getSource(),
                                        StringArgumentType.getString(command, "template"), null))
                                .then(Commands.argument("player", StringArgumentType.word())
                                        .executes(command -> parse(ctx, module, command.getSource(),
                                                StringArgumentType.getString(command, "template"),
                                                StringArgumentType.getString(command, "player"))))));
    }

    private static int list(ModuleContext ctx, PlaceholdersModule module, CommandSourceStack source) {
        if (!module.isEnabled()) {
            source.sendFailure(Component.literal(ctx.messages().getColored("common.module_unavailable", "placeholders")));
            return 0;
        }
        var keys = ctx.placeholders().keys();
        source.sendSuccess(() -> Component.literal(ctx.messages().getColored("placeholders.registered", keys.size())), false);
        for (String key : keys) {
            String display = "%" + key.replace(':', '_') + "%";
            source.sendSuccess(() -> Component.literal(display), false);
        }
        return 1;
    }

    private static int parse(ModuleContext ctx,
                             PlaceholdersModule module,
                             CommandSourceStack source,
                             String template,
                             String playerName) {
        if (!module.isEnabled()) {
            source.sendFailure(Component.literal(ctx.messages().getColored("common.module_unavailable", "placeholders")));
            return 0;
        }
        ServerPlayer player = null;
        if (playerName != null) {
            player = source.getServer().getPlayerList().getPlayerByName(playerName);
            if (player == null) {
                source.sendFailure(Component.literal(ctx.messages().getColored("common.player_offline", playerName)));
                return 0;
            }
        }
        PlaceholderContext context = player == null
                ? new PlaceholderContext(null, "minecraft:overworld", null)
                : new PlaceholderContext(player.getUUID(),
                        player.serverLevel().dimension().location().toString(),
                        player.blockPosition());
        String resolved = ctx.placeholders().resolve(template, context);
        source.sendSuccess(() -> Component.literal("template: " + template), false);
        source.sendSuccess(() -> Component.literal("result: " + resolved), false);
        return 1;
    }
}