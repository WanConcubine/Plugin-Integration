package dev.pi.module.claims;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import dev.pi.api.claim.ClaimProvider;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public final class ClaimsCommands {

    private ClaimsCommands() {
    }

    public static List<LiteralArgumentBuilder<CommandSourceStack>> build(ClaimsModule module) {
        LiteralArgumentBuilder<CommandSourceStack> claim = Commands.literal("claim")
                .executes(ctx -> create(module, ctx.getSource()))
                .then(Commands.literal("list")
                        .executes(ctx -> list(module, ctx.getSource())))
                .then(Commands.literal("trust")
                        .then(Commands.argument("player", StringArgumentType.word())
                                .suggests((ctx, builder) -> suggestPlayers(ctx.getSource(), builder))
                                .executes(ctx -> trust(module, ctx.getSource(),
                                        StringArgumentType.getString(ctx, "player"), true))))
                .then(Commands.literal("untrust")
                        .then(Commands.argument("player", StringArgumentType.word())
                                .suggests((ctx, builder) -> suggestPlayers(ctx.getSource(), builder))
                                .executes(ctx -> trust(module, ctx.getSource(),
                                        StringArgumentType.getString(ctx, "player"), false))))
                .then(Commands.literal("flag")
                        .then(Commands.argument("flag", StringArgumentType.word())
                                .suggests((ctx, builder) -> suggestFlags(builder))
                                .then(Commands.argument("value", StringArgumentType.word())
                                        .suggests((ctx, builder) -> suggestValues(builder))
                                        .executes(ctx -> flag(module, ctx.getSource(),
                                                StringArgumentType.getString(ctx, "flag"),
                                                StringArgumentType.getString(ctx, "value"))))));
        return List.of(claim, Commands.literal("unclaim")
                .executes(ctx -> unclaim(module, ctx.getSource())));
    }

    public static LiteralArgumentBuilder<CommandSourceStack> piRoot(ClaimsModule module) {
        return Commands.literal("claims")
                .then(Commands.literal("list")
                        .executes(ctx -> adminList(module, ctx.getSource(), null))
                        .then(Commands.argument("player", StringArgumentType.word())
                                .suggests((ctx, builder) -> suggestPlayers(ctx.getSource(), builder))
                                .executes(ctx -> adminList(module, ctx.getSource(),
                                        StringArgumentType.getString(ctx, "player")))))
                .then(Commands.literal("unclaim")
                        .then(Commands.argument("player", StringArgumentType.word())
                                .suggests((ctx, builder) -> suggestPlayers(ctx.getSource(), builder))
                                .then(Commands.argument("world", ResourceLocationArgument.id())
                                        .then(Commands.argument("chunkX", IntegerArgumentType.integer())
                                                .then(Commands.argument("chunkZ", IntegerArgumentType.integer())
                                                        .executes(ctx -> adminUnclaim(module, ctx.getSource(),
                                                                StringArgumentType.getString(ctx, "player"),
                                                                ResourceLocationArgument.getId(ctx, "world").toString(),
                                                                IntegerArgumentType.getInteger(ctx, "chunkX"),
                                                                IntegerArgumentType.getInteger(ctx, "chunkZ"))))))))
                .then(Commands.literal("flag")
                        .then(Commands.argument("player", StringArgumentType.word())
                                .suggests((ctx, builder) -> suggestPlayers(ctx.getSource(), builder))
                                .then(Commands.argument("world", ResourceLocationArgument.id())
                                        .then(Commands.argument("chunkX", IntegerArgumentType.integer())
                                                .then(Commands.argument("chunkZ", IntegerArgumentType.integer())
                                                        .then(Commands.argument("flag", StringArgumentType.word())
                                                                .suggests((ctx, builder) -> suggestFlags(builder))
                                                                .then(Commands.argument("value", StringArgumentType.word())
                                                                        .suggests((ctx, builder) -> suggestValues(builder))
                                                                        .executes(ctx -> adminFlag(module, ctx.getSource(),
                                                                                StringArgumentType.getString(ctx, "player"),
                                                                                ResourceLocationArgument.getId(ctx, "world").toString(),
                                                                                IntegerArgumentType.getInteger(ctx, "chunkX"),
                                                                                IntegerArgumentType.getInteger(ctx, "chunkZ"),
                                                                                StringArgumentType.getString(ctx, "flag"),
                                                                                StringArgumentType.getString(ctx, "value"))))))))));
    }

    private static int create(ClaimsModule module, CommandSourceStack source) {
        if (!enabled(module, source)) {
            return 0;
        }
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            fail(source, module.messages().getColored("common.player_only"));
            return 0;
        }
        ClaimsModule.Outcome outcome = module.createClaim(player);
        if (!outcome.success()) {
            fail(source, outcome.message());
            return 0;
        }
        success(source, outcome.message());
        return 1;
    }

    private static int unclaim(ClaimsModule module, CommandSourceStack source) {
        if (!enabled(module, source)) {
            return 0;
        }
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            fail(source, module.messages().getColored("common.player_only"));
            return 0;
        }
        ChunkPos chunk = player.chunkPosition();
        String world = player.serverLevel().dimension().location().toString();
        Optional<ClaimsService.Claim> claim = module.service().claim(world, chunk.x, chunk.z);
        if (claim.isEmpty()) {
            fail(source, module.messages().getColored("claims.not_in_claim"));
            return 0;
        }
        if (!claim.get().owner().equals(player.getUUID())) {
            fail(source, module.messages().getColored("claims.not_in_claim"));
            return 0;
        }
        if (!module.service().delete(claim.get())) {
            fail(source, module.messages().getColored("claims.unclaim_failed"));
            return 0;
        }
        success(source, module.messages().getColored("claims.unclaimed"));
        return 1;
    }

    private static int list(ClaimsModule module, CommandSourceStack source) {
        if (!enabled(module, source)) {
            return 0;
        }
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            fail(source, module.messages().getColored("common.player_only"));
            return 0;
        }
        List<ClaimsService.Claim> claims = module.service().claimsByOwner(player.getUUID());
        if (claims.isEmpty()) {
            success(source, module.messages().getColored("claims.none_yours"));
            return 1;
        }
        success(source, module.messages().getColored("claims.your_list", claims.size()));
        for (ClaimsService.Claim claim : claims) {
            success(source, line(claim));
        }
        return 1;
    }

    private static int trust(ClaimsModule module, CommandSourceStack source, String targetName, boolean add) {
        if (!enabled(module, source)) {
            return 0;
        }
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            fail(source, module.messages().getColored("common.player_only"));
            return 0;
        }
        Optional<ClaimsService.Claim> claim = currentOwnedClaim(module, player);
        if (claim.isEmpty()) {
            fail(source, module.messages().getColored("claims.not_in_claim"));
            return 0;
        }
        Resolved target = resolve(source, targetName);
        if (target == null) {
            fail(source, module.messages().getColored("common.player_not_found", targetName));
            return 0;
        }
        if (target.uuid().equals(player.getUUID())) {
            fail(source, module.messages().getColored("claims.trust.self"));
            return 0;
        }
        if (add) {
            if (module.service().addTrust(claim.get(), target.uuid())) {
                success(source, module.messages().getColored("claims.trust.added", target.name()));
                return 1;
            }
        } else if (module.service().removeTrust(claim.get(), target.uuid())) {
            success(source, module.messages().getColored("claims.trust.removed", target.name()));
            return 1;
        }
        fail(source, module.messages().getColored("common.request_failed"));
        return 0;
    }

    private static int flag(ClaimsModule module, CommandSourceStack source, String rawFlag, String rawValue) {
        if (!enabled(module, source)) {
            return 0;
        }
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            fail(source, module.messages().getColored("common.player_only"));
            return 0;
        }
        Optional<ClaimsService.Claim> claim = currentOwnedClaim(module, player);
        if (claim.isEmpty()) {
            fail(source, module.messages().getColored("claims.not_in_claim"));
            return 0;
        }
        String flag = validateFlag(module, source, rawFlag);
        String value = validateValue(module, source, rawValue);
        if (flag == null || value == null) {
            return 0;
        }
        if (!module.service().setFlag(claim.get(), flag, value)) {
            fail(source, module.messages().getColored("claims.flag.failed"));
            return 0;
        }
        success(source, module.messages().getColored("claims.flag.set", flag, value));
        return 1;
    }

    private static int adminList(ClaimsModule module, CommandSourceStack source, String targetName) {
        if (!enabled(module, source)) {
            return 0;
        }
        List<ClaimsService.Claim> claims;
        if (targetName == null) {
            claims = module.service().allClaims();
        } else {
            Resolved target = resolve(source, targetName);
            if (target == null) {
                fail(source, module.messages().getColored("common.player_not_found", targetName));
                return 0;
            }
            claims = module.service().claimsByOwner(target.uuid());
        }
        if (claims.isEmpty()) {
            success(source, module.messages().getColored("claims.none"));
            return 1;
        }
        success(source, module.messages().getColored("claims.total", claims.size()));
        int count = 0;
        for (ClaimsService.Claim claim : claims) {
            if (count++ >= 100) {
                break;
            }
            success(source, ownerName(source, claim.owner()) + "  " + line(claim));
        }
        return 1;
    }

    private static String ownerName(CommandSourceStack source, UUID owner) {
        ServerPlayer online = source.getServer().getPlayerList().getPlayer(owner);
        if (online != null) {
            return online.getGameProfile().getName();
        }
        var cache = source.getServer().getProfileCache();
        if (cache != null) {
            return cache.get(owner).map(GameProfile::getName).orElse(owner.toString());
        }
        return owner.toString();
    }

    private static int adminUnclaim(ClaimsModule module, CommandSourceStack source, String targetName,
                                    String world, int chunkX, int chunkZ) {
        if (!enabled(module, source)) {
            return 0;
        }
        Resolved target = resolve(source, targetName);
        if (target == null) {
            fail(source, module.messages().getColored("common.player_not_found", targetName));
            return 0;
        }
        Optional<ClaimsService.Claim> claim = module.service().claim(world, chunkX, chunkZ);
        if (claim.isEmpty()) {
            fail(source, module.messages().getColored("claims.chunk_no_claim"));
            return 0;
        }
        if (!claim.get().owner().equals(target.uuid())) {
            fail(source, module.messages().getColored("claims.not_yours_target", target.name()));
            return 0;
        }
        if (!module.service().delete(claim.get())) {
            fail(source, module.messages().getColored("claims.delete_failed"));
            return 0;
        }
        success(source, module.messages().getColored("claims.deleted",
                target.name(), world, chunkX, chunkZ));
        return 1;
    }

    private static int adminFlag(ClaimsModule module, CommandSourceStack source, String targetName,
                                 String world, int chunkX, int chunkZ, String rawFlag, String rawValue) {
        if (!enabled(module, source)) {
            return 0;
        }
        Resolved target = resolve(source, targetName);
        if (target == null) {
            fail(source, module.messages().getColored("common.player_not_found", targetName));
            return 0;
        }
        Optional<ClaimsService.Claim> claim = module.service().claim(world, chunkX, chunkZ);
        if (claim.isEmpty()) {
            fail(source, module.messages().getColored("claims.chunk_no_claim"));
            return 0;
        }
        if (!claim.get().owner().equals(target.uuid())) {
            fail(source, module.messages().getColored("claims.not_yours_target", target.name()));
            return 0;
        }
        String flag = validateFlag(module, source, rawFlag);
        String value = validateValue(module, source, rawValue);
        if (flag == null || value == null) {
            return 0;
        }
        if (!module.service().setFlag(claim.get(), flag, value)) {
            fail(source, module.messages().getColored("claims.flag.failed"));
            return 0;
        }
        success(source, module.messages().getColored("claims.flag.set_in_claim",
                world, chunkX, chunkZ, flag, value));
        return 1;
    }

    private static Optional<ClaimsService.Claim> currentOwnedClaim(ClaimsModule module, ServerPlayer player) {
        ChunkPos chunk = player.chunkPosition();
        String world = player.serverLevel().dimension().location().toString();
        Optional<ClaimsService.Claim> claim = module.service().claim(world, chunk.x, chunk.z);
        return claim.filter(value -> value.owner().equals(player.getUUID()));
    }

    private static String validateFlag(ClaimsModule module, CommandSourceStack source, String raw) {
        String flag = raw.toLowerCase(Locale.ROOT);
        for (String known : ClaimsSettings.FLAGS) {
            if (known.equals(flag)) {
                return flag;
            }
        }
        fail(source, module.messages().getColored("claims.unknown_flag", raw));
        return null;
    }

    private static String validateValue(ClaimsModule module, CommandSourceStack source, String raw) {
        String value = raw.toLowerCase(Locale.ROOT);
        if (value.equals("allow") || value.equals("deny")) {
            return value;
        }
        fail(source, module.messages().getColored("claims.flag_value_invalid"));
        return null;
    }

    private static boolean enabled(ClaimsModule module, CommandSourceStack source) {
        if (!module.isEnabled()) {
            fail(source, module.messages().getColored("common.module_unavailable", "claims"));
            return false;
        }
        return true;
    }

    private static String line(ClaimsService.Claim claim) {
        String flags = "build=" + claim.flags().getOrDefault("build", "?")
                + " pvp=" + claim.flags().getOrDefault("pvp", "?");
        return claim.world() + " " + claim.chunkX() + "," + claim.chunkZ() + "  " + flags;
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

    private static CompletableFuture<Suggestions> suggestFlags(SuggestionsBuilder builder) {
        for (String flag : ClaimsSettings.FLAGS) {
            builder.suggest(flag);
        }
        return builder.buildFuture();
    }

    private static CompletableFuture<Suggestions> suggestValues(SuggestionsBuilder builder) {
        builder.suggest("allow");
        builder.suggest("deny");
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