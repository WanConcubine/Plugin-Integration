package dev.pi.module.chat;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public final class ChatCommands {

    private ChatCommands() {
    }

    public static List<LiteralArgumentBuilder<CommandSourceStack>> build(ChatModule module) {
        List<LiteralArgumentBuilder<CommandSourceStack>> commands = new ArrayList<>();
        commands.add(Commands.literal("nick")
                .then(Commands.argument("name", StringArgumentType.word())
                        .suggests((ctx, builder) -> {
                            builder.suggest("off");
                            return builder.buildFuture();
                        })
                        .executes(ctx -> nick(module, ctx.getSource(),
                                StringArgumentType.getString(ctx, "name")))));
        commands.add(Commands.literal("reply")
                .then(Commands.argument("message", StringArgumentType.greedyString())
                        .executes(ctx -> reply(module, ctx.getSource(),
                                StringArgumentType.getString(ctx, "message")))));
        return commands;
    }

    public static LiteralArgumentBuilder<CommandSourceStack> piRoot(ChatModule module) {
        return Commands.literal("chat")
                .then(Commands.literal("mute")
                        .then(Commands.argument("player", StringArgumentType.word())
                                .suggests((ctx, builder) -> suggestPlayers(ctx.getSource(), builder))
                                .executes(ctx -> mute(module, ctx.getSource(),
                                        StringArgumentType.getString(ctx, "player"),
                                        null, ""))
                                .then(Commands.argument("duration", StringArgumentType.word())
                                        .executes(ctx -> mute(module, ctx.getSource(),
                                                StringArgumentType.getString(ctx, "player"),
                                                StringArgumentType.getString(ctx, "duration"), ""))
                                        .then(Commands.argument("reason", StringArgumentType.greedyString())
                                                .executes(ctx -> mute(module, ctx.getSource(),
                                                        StringArgumentType.getString(ctx, "player"),
                                                        StringArgumentType.getString(ctx, "duration"),
                                                        StringArgumentType.getString(ctx, "reason")))))))
                .then(Commands.literal("unmute")
                        .then(Commands.argument("player", StringArgumentType.word())
                                .suggests((ctx, builder) -> suggestPlayers(ctx.getSource(), builder))
                                .executes(ctx -> unmute(module, ctx.getSource(),
                                        StringArgumentType.getString(ctx, "player")))));
    }

    private static int nick(ChatModule module, CommandSourceStack source, String name) {
        if (!enabled(module, source)) {
            return 0;
        }
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            fail(source, module.messages().getColored("common.player_only"));
            return 0;
        }
        return module.setNickname(player, name) ? 1 : 0;
    }

    private static int reply(ChatModule module, CommandSourceStack source, String message) {
        if (!enabled(module, source)) {
            return 0;
        }
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            fail(source, module.messages().getColored("common.player_only"));
            return 0;
        }
        if (!module.privateEnabled()) {
            fail(source, module.messages().getColored("chat.private.disabled"));
            return 0;
        }
        UUID targetId = module.replyTarget(player.getUUID());
        if (targetId == null) {
            fail(source, module.messages().getColored("chat.reply.no_target"));
            return 0;
        }
        ServerPlayer target = source.getServer().getPlayerList().getPlayer(targetId);
        if (target == null) {
            fail(source, module.messages().getColored("chat.reply.target_offline"));
            return 0;
        }
        return module.sendPrivate(player, target, message) ? 1 : 0;
    }

    private static int mute(ChatModule module, CommandSourceStack source, String targetName,
                            String rawDuration, String reason) {
        if (!enabled(module, source)) {
            return 0;
        }
        Resolved target = resolve(source, targetName);
        if (target == null) {
            fail(source, module.messages().getColored("common.player_not_found", targetName));
            return 0;
        }
        long until;
        if (rawDuration == null) {
            int defaultSeconds = (int) Math.min(Integer.MAX_VALUE, module.settings().muteDefaultSeconds());
            until = defaultSeconds <= 0 ? Long.MAX_VALUE
                    : System.currentTimeMillis() + defaultSeconds * 1000L;
        } else if (rawDuration.equalsIgnoreCase("perm")
                || rawDuration.equalsIgnoreCase("permanent")
                || rawDuration.equals("0")) {
            until = Long.MAX_VALUE;
        } else {
            int seconds = ChatSettings.seconds(rawDuration, -1);
            if (seconds <= 0) {
                fail(source, module.messages().getColored("chat.mute.duration_invalid"));
                return 0;
            }
            until = System.currentTimeMillis() + seconds * 1000L;
        }
        UUID by = source.getPlayer() == null ? null : source.getPlayer().getUUID();
        module.mute(target.uuid(), until, reason, by);
        ServerPlayer online = target.player();
        if (online != null) {
            module.notifyMuted(online);
        }
        String display = until == Long.MAX_VALUE
                ? module.messages().getColored("common.permanent")
                : ChatModule.duration(
                Math.max(1, (until - System.currentTimeMillis() + 999) / 1000));
        success(source, module.messages().getColored("chat.mute.done", target.name(), display,
                reason.isBlank() ? "" : module.messages().getColored("chat.mute.reason_suffix", reason)));
        return 1;
    }

    private static int unmute(ChatModule module, CommandSourceStack source, String targetName) {
        if (!enabled(module, source)) {
            return 0;
        }
        Resolved target = resolve(source, targetName);
        if (target == null) {
            fail(source, module.messages().getColored("common.player_not_found", targetName));
            return 0;
        }
        if (module.unmute(target.uuid())) {
            success(source, module.messages().getColored("chat.unmute.done", target.name()));
            return 1;
        }
        fail(source, module.messages().getColored("chat.unmute.not_muted", target.name()));
        return 0;
    }

    private static boolean enabled(ChatModule module, CommandSourceStack source) {
        if (!module.isEnabled()) {
            fail(source, module.messages().getColored("common.module_unavailable", "chat"));
            return false;
        }
        return true;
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
}