package dev.pi.spike;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Locale;
import java.util.regex.Pattern;

public final class SpikeCommands {

    private static final Logger LOG = LoggerFactory.getLogger("pi.spike.commands");
    private static final Pattern NAME = Pattern.compile("[a-z0-9_-]{1,32}");

    private SpikeCommands() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("piworldspike")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("create")
                        .then(Commands.argument("name", StringArgumentType.word())
                                .executes(ctx -> create(ctx.getSource(),
                                        StringArgumentType.getString(ctx, "name")))))
                .then(Commands.literal("load")
                        .then(Commands.argument("name", StringArgumentType.word())
                                .executes(ctx -> create(ctx.getSource(),
                                        StringArgumentType.getString(ctx, "name")))))
                .then(Commands.literal("unload")
                        .then(Commands.argument("name", StringArgumentType.word())
                                .executes(ctx -> unload(ctx.getSource(),
                                        StringArgumentType.getString(ctx, "name")))))
                .then(Commands.literal("delete")
                        .then(Commands.argument("name", StringArgumentType.word())
                                .executes(ctx -> delete(ctx.getSource(),
                                        StringArgumentType.getString(ctx, "name")))))
                .then(Commands.literal("list")
                        .executes(ctx -> list(ctx.getSource())))
                .then(Commands.literal("tp")
                        .then(Commands.argument("player", StringArgumentType.word())
                                .then(Commands.argument("name", StringArgumentType.word())
                                        .executes(ctx -> teleport(ctx.getSource(),
                                                StringArgumentType.getString(ctx, "player"),
                                                StringArgumentType.getString(ctx, "name"))))))
                .then(Commands.literal("rules")
                        .then(Commands.argument("name", StringArgumentType.word())
                                .then(Commands.argument("value", StringArgumentType.word())
                                        .executes(ctx -> rules(ctx.getSource(),
                                                StringArgumentType.getString(ctx, "name"),
                                                StringArgumentType.getString(ctx, "value"))))))
                .then(Commands.literal("rulesinfo")
                        .then(Commands.argument("name", StringArgumentType.word())
                                .executes(ctx -> rulesInfo(ctx.getSource(),
                                        StringArgumentType.getString(ctx, "name")))))
                .then(Commands.literal("reset")
                        .then(Commands.argument("name", StringArgumentType.word())
                                .executes(ctx -> reset(ctx.getSource(),
                                        StringArgumentType.getString(ctx, "name")))))
                .then(Commands.literal("sync")
                        .executes(ctx -> sync(ctx.getSource())));
        dispatcher.register(root);
    }

    private static int create(CommandSourceStack source, String name) {
        if (!valid(source, name)) {
            return 0;
        }
        return run(source, () -> {
            var level = WorldsSpike.create(source.getServer(), name);
            source.sendSuccess(() -> Component.literal("spike world loaded: " + level.dimension().location()), false);
        });
    }

    private static int unload(CommandSourceStack source, String name) {
        if (!valid(source, name)) {
            return 0;
        }
        return run(source, () -> {
            boolean ok = WorldsSpike.unload(source.getServer(), name);
            source.sendSuccess(() -> Component.literal("spike unload: " + ok), false);
        });
    }

    private static int delete(CommandSourceStack source, String name) {
        if (!valid(source, name)) {
            return 0;
        }
        return run(source, () -> {
            boolean ok = WorldsSpike.delete(source.getServer(), name);
            source.sendSuccess(() -> Component.literal("spike delete: " + ok), false);
        });
    }

    private static int list(CommandSourceStack source) {
        String text = WorldsSpike.list(source.getServer());
        for (String line : text.split("\n")) {
            if (!line.isBlank()) {
                source.sendSuccess(() -> Component.literal(line), false);
            }
        }
        return 1;
    }

    private static int teleport(CommandSourceStack source, String playerName, String name) {
        if (!valid(source, name)) {
            return 0;
        }
        ServerPlayer player = source.getServer().getPlayerList().getPlayerByName(playerName);
        if (player == null) {
            source.sendFailure(Component.literal("player not online: " + playerName));
            return 0;
        }
        return run(source, () -> {
            var level = WorldsSpike.teleport(player, name);
            source.sendSuccess(() -> Component.literal("teleported " + playerName + " to "
                    + level.dimension().location() + " at " + player.blockPosition()), false);
        });
    }

    private static int rules(CommandSourceStack source, String name, String rawValue) {
        if (!valid(source, name)) {
            return 0;
        }
        boolean value = rawValue.equalsIgnoreCase("true");
        if (!value && !rawValue.equalsIgnoreCase("false")) {
            source.sendFailure(Component.literal("value must be true/false"));
            return 0;
        }
        return run(source, () -> {
            WorldsSpike.attachRules(source.getServer(), name, value);
            source.sendSuccess(() -> Component.literal("attached rules to spike_" + name
                    + " keepInventory=" + value), false);
        });
    }

    private static int rulesInfo(CommandSourceStack source, String name) {
        if (!valid(source, name)) {
            return 0;
        }
        return run(source, () -> {
            String info = WorldsSpike.rulesInfo(source.getServer(), name);
            for (String line : info.split("\n")) {
                source.sendSuccess(() -> Component.literal(line), false);
            }
        });
    }

    private static int reset(CommandSourceStack source, String name) {
        if (!valid(source, name)) {
            return 0;
        }
        return run(source, () -> {
            WorldsSpike.resetRules(source.getServer(), name);
            source.sendSuccess(() -> Component.literal("detached spike rules: " + name), false);
        });
    }

    private static int sync(CommandSourceStack source) {
        return run(source, () -> {
            SpikeWorldRules.sync(source.getServer());
            source.sendSuccess(() -> Component.literal("synced non-overridden rules"), false);
        });
    }

    private static boolean valid(CommandSourceStack source, String name) {
        if (NAME.matcher(name.toLowerCase(Locale.ROOT)).matches()) {
            return true;
        }
        source.sendFailure(Component.literal("invalid name (a-z0-9_-): " + name));
        return false;
    }

    private static int run(CommandSourceStack source, Runnable action) {
        try {
            action.run();
            return 1;
        } catch (Throwable throwable) {
            LOG.error("spike command failed", throwable);
            source.sendFailure(Component.literal("spike failed: " + throwable.getClass().getSimpleName()
                    + ": " + throwable.getMessage()));
            return 0;
        }
    }
}