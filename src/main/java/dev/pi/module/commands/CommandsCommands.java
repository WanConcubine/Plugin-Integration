package dev.pi.module.commands;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.mojang.authlib.GameProfile;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public final class CommandsCommands {

    private CommandsCommands() {
    }

    public static List<LiteralArgumentBuilder<CommandSourceStack>> build(CommandsModule module) {
        List<LiteralArgumentBuilder<CommandSourceStack>> commands = new ArrayList<>();
        commands.add(Commands.literal("sethome")
                .executes(ctx -> setHome(module, ctx.getSource(), module.settings().defaultHomeName()))
                .then(Commands.argument("name", StringArgumentType.word())
                        .executes(ctx -> setHome(module, ctx.getSource(),
                                StringArgumentType.getString(ctx, "name")))));
        commands.add(Commands.literal("home")
                .executes(ctx -> home(module, ctx.getSource(), null))
                .then(Commands.argument("name", StringArgumentType.word())
                        .suggests((ctx, builder) -> suggestHomes(module, ctx.getSource(), builder))
                        .executes(ctx -> home(module, ctx.getSource(),
                                StringArgumentType.getString(ctx, "name")))));
        commands.add(Commands.literal("delhome")
                .then(Commands.argument("name", StringArgumentType.word())
                        .suggests((ctx, builder) -> suggestHomes(module, ctx.getSource(), builder))
                        .executes(ctx -> delHome(module, ctx.getSource(),
                                StringArgumentType.getString(ctx, "name")))));
        commands.add(Commands.literal("listhomes")
                .executes(ctx -> listHomes(module, ctx.getSource(), null))
                .then(Commands.argument("player", StringArgumentType.word())
                        .suggests((ctx, builder) -> suggestPlayers(ctx.getSource(), builder))
                        .executes(ctx -> listHomes(module, ctx.getSource(),
                                StringArgumentType.getString(ctx, "player")))));

        commands.add(Commands.literal("warp")
                .then(Commands.argument("name", StringArgumentType.word())
                        .suggests((ctx, builder) -> suggestWarps(module, ctx.getSource(), builder))
                        .executes(ctx -> warp(module, ctx.getSource(),
                                StringArgumentType.getString(ctx, "name")))));
        commands.add(Commands.literal("warps")
                .executes(ctx -> listWarps(module, ctx.getSource())));
        commands.add(Commands.literal("setwarp")
                .requires(source -> source.hasPermission(2))
                .then(Commands.argument("name", StringArgumentType.word())
                        .executes(ctx -> setWarp(module, ctx.getSource(),
                                StringArgumentType.getString(ctx, "name")))));
        commands.add(Commands.literal("delwarp")
                .requires(source -> source.hasPermission(2))
                .then(Commands.argument("name", StringArgumentType.word())
                        .suggests((ctx, builder) -> suggestWarps(module, ctx.getSource(), builder))
                        .executes(ctx -> delWarp(module, ctx.getSource(),
                                StringArgumentType.getString(ctx, "name")))));

        commands.add(Commands.literal("spawn")
                .executes(ctx -> spawn(module, ctx.getSource())));
        commands.add(Commands.literal("tpa")
                .then(Commands.argument("player", StringArgumentType.word())
                        .suggests((ctx, builder) -> suggestPlayers(ctx.getSource(), builder))
                        .executes(ctx -> tpa(module, ctx.getSource(),
                                StringArgumentType.getString(ctx, "player"), false))));
        commands.add(Commands.literal("tpahere")
                .then(Commands.argument("player", StringArgumentType.word())
                        .suggests((ctx, builder) -> suggestPlayers(ctx.getSource(), builder))
                        .executes(ctx -> tpa(module, ctx.getSource(),
                                StringArgumentType.getString(ctx, "player"), true))));
        commands.add(Commands.literal("tpaccept")
                .executes(ctx -> tpaAccept(module, ctx.getSource(), null))
                .then(Commands.argument("player", StringArgumentType.word())
                        .suggests((ctx, builder) -> suggestPendingTpa(module, ctx.getSource(), builder))
                        .executes(ctx -> tpaAccept(module, ctx.getSource(),
                                StringArgumentType.getString(ctx, "player")))));
        commands.add(Commands.literal("tpdeny")
                .executes(ctx -> tpaDeny(module, ctx.getSource(), null))
                .then(Commands.argument("player", StringArgumentType.word())
                        .suggests((ctx, builder) -> suggestPendingTpa(module, ctx.getSource(), builder))
                        .executes(ctx -> tpaDeny(module, ctx.getSource(),
                                StringArgumentType.getString(ctx, "player")))));
        commands.add(Commands.literal("tptoggle")
                .executes(ctx -> {
                    ServerPlayer player = player(module, source(ctx));
                    return player == null ? 0 : (module.toggleTpa(player) ? 1 : 1);
                }));
        commands.add(Commands.literal("back")
                .executes(ctx -> back(module, ctx.getSource())));

        commands.add(Commands.literal("rtp")
                .executes(ctx -> rtp(module, ctx.getSource())));
        commands.add(Commands.literal("top")
                .executes(ctx -> top(module, ctx.getSource())));
        commands.add(Commands.literal("jump")
                .executes(ctx -> jump(module, ctx.getSource())));

        commands.add(Commands.literal("whois")
                .executes(ctx -> whois(module, ctx.getSource(), null))
                .then(Commands.argument("player", StringArgumentType.word())
                        .suggests((ctx, builder) -> suggestPlayers(ctx.getSource(), builder))
                        .executes(ctx -> whois(module, ctx.getSource(),
                                StringArgumentType.getString(ctx, "player")))));
        commands.add(Commands.literal("seen")
                .then(Commands.argument("player", StringArgumentType.word())
                        .suggests((ctx, builder) -> suggestPlayers(ctx.getSource(), builder))
                        .executes(ctx -> seen(module, ctx.getSource(),
                                StringArgumentType.getString(ctx, "player")))));
        commands.add(Commands.literal("afk")
                .executes(ctx -> {
                    ServerPlayer player = player(module, source(ctx));
                    return player == null ? 0 : (module.toggleAfk(player) ? 1 : 1);
                }));
        commands.add(Commands.literal("ping")
                .executes(ctx -> ping(module, ctx.getSource(), null))
                .then(Commands.argument("player", StringArgumentType.word())
                        .suggests((ctx, builder) -> suggestPlayers(ctx.getSource(), builder))
                        .executes(ctx -> ping(module, ctx.getSource(),
                                StringArgumentType.getString(ctx, "player")))));

        commands.add(Commands.literal("trash")
                .executes(ctx -> trash(module, ctx.getSource())));
        commands.add(Commands.literal("hat")
                .executes(ctx -> hat(module, ctx.getSource())));
        commands.add(Commands.literal("more")
                .executes(ctx -> more(module, ctx.getSource())));
        commands.add(Commands.literal("repair")
                .executes(ctx -> repair(module, ctx.getSource(), false))
                .then(Commands.literal("hand").executes(ctx -> repair(module, ctx.getSource(), false)))
                .then(Commands.literal("all").executes(ctx -> repair(module, ctx.getSource(), true))));
        commands.add(Commands.literal("workbench")
                .executes(ctx -> workbench(module, ctx.getSource())));

        commands.add(Commands.literal("tppos")
                .requires(source -> source.hasPermission(2))
                .then(Commands.argument("args", StringArgumentType.greedyString())
                        .executes(ctx -> tppos(module, ctx.getSource(),
                                StringArgumentType.getString(ctx, "args")))));
        commands.add(Commands.literal("tphere")
                .requires(source -> source.hasPermission(2))
                .then(Commands.argument("player", StringArgumentType.word())
                        .suggests((ctx, builder) -> suggestPlayers(ctx.getSource(), builder))
                        .executes(ctx -> tphere(module, ctx.getSource(),
                                StringArgumentType.getString(ctx, "player")))));

        commands.add(Commands.literal("fly")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> fly(module, ctx.getSource(), null))
                .then(Commands.argument("player", StringArgumentType.word())
                        .suggests((ctx, builder) -> suggestPlayers(ctx.getSource(), builder))
                        .executes(ctx -> fly(module, ctx.getSource(),
                                StringArgumentType.getString(ctx, "player")))));
        commands.add(Commands.literal("god")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> god(module, ctx.getSource(), null))
                .then(Commands.argument("player", StringArgumentType.word())
                        .suggests((ctx, builder) -> suggestPlayers(ctx.getSource(), builder))
                        .executes(ctx -> god(module, ctx.getSource(),
                                StringArgumentType.getString(ctx, "player")))));
        commands.add(Commands.literal("heal")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> heal(module, ctx.getSource(), null))
                .then(Commands.argument("player", StringArgumentType.word())
                        .suggests((ctx, builder) -> suggestPlayers(ctx.getSource(), builder))
                        .executes(ctx -> heal(module, ctx.getSource(),
                                StringArgumentType.getString(ctx, "player")))));
        commands.add(Commands.literal("feed")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> feed(module, ctx.getSource(), null))
                .then(Commands.argument("player", StringArgumentType.word())
                        .suggests((ctx, builder) -> suggestPlayers(ctx.getSource(), builder))
                        .executes(ctx -> feed(module, ctx.getSource(),
                                StringArgumentType.getString(ctx, "player")))));
        commands.add(Commands.literal("speed")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("walk")
                        .then(Commands.argument("value", IntegerArgumentType.integer(0, 10))
                                .executes(ctx -> speed(module, ctx.getSource(), false,
                                        IntegerArgumentType.getInteger(ctx, "value"), null))
                                .then(Commands.argument("player", StringArgumentType.word())
                                        .suggests((ctx, builder) -> suggestPlayers(ctx.getSource(), builder))
                                        .executes(ctx -> speed(module, ctx.getSource(), false,
                                                IntegerArgumentType.getInteger(ctx, "value"),
                                                StringArgumentType.getString(ctx, "player"))))))
                .then(Commands.literal("fly")
                        .then(Commands.argument("value", IntegerArgumentType.integer(0, 10))
                                .executes(ctx -> speed(module, ctx.getSource(), true,
                                        IntegerArgumentType.getInteger(ctx, "value"), null))
                                .then(Commands.argument("player", StringArgumentType.word())
                                        .suggests((ctx, builder) -> suggestPlayers(ctx.getSource(), builder))
                                        .executes(ctx -> speed(module, ctx.getSource(), true,
                                                IntegerArgumentType.getInteger(ctx, "value"),
                                                StringArgumentType.getString(ctx, "player")))))));

        return commands;
    }

    private static CommandSourceStack source(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx) {
        return ctx.getSource();
    }

    private static ServerPlayer player(CommandsModule module, CommandSourceStack source) {
        ServerPlayer player = CommandsUtil.player(source);
        if (player == null) {
            CommandsUtil.fail(source, module.messages().getColored("common.player_only"));
        }
        return player;
    }

    private static boolean ready(CommandsModule module, CommandSourceStack source) {
        if (!module.ready().isDone()) {
            CommandsUtil.fail(source, module.messages().getColored("commands.data_loading"));
            return false;
        }
        return true;
    }

    private static int setHome(CommandsModule module, CommandSourceStack source, String rawName) {
        if (!module.settings().homesEnabled()) {
            CommandsUtil.fail(source, module.messages().getColored("commands.homes.disabled"));
            return 0;
        }
        ServerPlayer player = player(module, source);
        if (player == null || !ready(module, source)) {
            return 0;
        }
        String name = rawName.toLowerCase(Locale.ROOT);
        if (!name.matches("[a-z0-9_-]{1,16}")) {
            CommandsUtil.fail(source, module.messages().getColored("commands.homes.name_invalid"));
            return 0;
        }
        int limit = source.hasPermission(2) ? 100 : module.settings().defaultHomeLimit();
        if (module.store().home(player.getUUID(), name).isEmpty()
                && module.store().homeCount(player.getUUID()) >= limit) {
            CommandsUtil.fail(source, module.messages().getColored("commands.homes.limit", limit));
            return 0;
        }
        module.store().setHome(player.getUUID(), new CommandsStore.Home(
                name,
                player.serverLevel().dimension().location().toString(),
                player.getX(), player.getY(), player.getZ(),
                player.getYRot(), player.getXRot()));
        CommandsUtil.success(source, module.messages().getColored("commands.homes.set", name));
        return 1;
    }

    private static int home(CommandsModule module, CommandSourceStack source, String rawName) {
        if (!module.settings().homesEnabled()) {
            CommandsUtil.fail(source, module.messages().getColored("commands.homes.disabled"));
            return 0;
        }
        ServerPlayer player = player(module, source);
        if (player == null || !ready(module, source)) {
            return 0;
        }
        Optional<CommandsStore.Home> home;
        if (rawName == null) {
            Optional<CommandsStore.Home> fallback = module.store().home(player.getUUID(),
                    module.settings().defaultHomeName().toLowerCase(Locale.ROOT));
            if (fallback.isPresent()) {
                home = fallback;
            } else {
                List<CommandsStore.Home> all = module.store().homes(player.getUUID());
                if (all.isEmpty()) {
                    CommandsUtil.fail(source, module.messages().getColored("commands.homes.none"));
                    return 0;
                }
                if (all.size() == 1) {
                    home = Optional.of(all.get(0));
                } else {
                    CommandsUtil.fail(source, module.messages().getColored("commands.homes.multiple",
                            String.join(", ", all.stream().map(CommandsStore.Home::name).toList())));
                    return 0;
                }
            }
        } else {
            home = module.store().home(player.getUUID(), rawName.toLowerCase(Locale.ROOT));
        }
        if (home.isEmpty()) {
            CommandsUtil.fail(source, module.messages().getColored("commands.homes.not_found", rawName));
            return 0;
        }
        CommandsStore.Home value = home.get();
        ServerLevel level = CommandsUtil.level(source, value.world());
        if (level == null) {
            CommandsUtil.fail(source, module.messages().getColored("commands.world_not_loaded", value.world()));
            return 0;
        }
        if (!module.settings().homesCrossWorld() && !CommandsUtil.sameLevel(player, level)) {
            CommandsUtil.fail(source, module.messages().getColored("commands.homes.cross_world_disabled"));
            return 0;
        }
        module.teleport().request(player, level, value.x(), value.y(), value.z(), value.yaw(), value.pitch(),
                "home", module.settings().homeWarmup(), module.settings().homeCooldown(), true);
        return 1;
    }

    private static int delHome(CommandsModule module, CommandSourceStack source, String rawName) {
        if (!module.settings().homesEnabled()) {
            CommandsUtil.fail(source, module.messages().getColored("commands.homes.disabled"));
            return 0;
        }
        ServerPlayer player = player(module, source);
        if (player == null || !ready(module, source)) {
            return 0;
        }
        String name = rawName.toLowerCase(Locale.ROOT);
        if (module.store().home(player.getUUID(), name).isEmpty()) {
            CommandsUtil.fail(source, module.messages().getColored("commands.homes.not_found", rawName));
            return 0;
        }
        module.store().deleteHome(player.getUUID(), name);
        CommandsUtil.success(source, module.messages().getColored("commands.homes.deleted", name));
        return 1;
    }

    private static int listHomes(CommandsModule module, CommandSourceStack source, String targetName) {
        if (!module.settings().homesEnabled()) {
            CommandsUtil.fail(source, module.messages().getColored("commands.homes.disabled"));
            return 0;
        }
        ServerPlayer self = player(module, source);
        if (self == null || !ready(module, source)) {
            return 0;
        }
        ServerPlayer target = targetName == null ? self : CommandsUtil.online(source, targetName);
        if (target == null) {
            CommandsUtil.fail(source, module.messages().getColored("common.player_offline", targetName));
            return 0;
        }
        if (target != self && !source.hasPermission(2)) {
            CommandsUtil.fail(source, module.messages().getColored("commands.homes.others_no_permission"));
            return 0;
        }
        List<CommandsStore.Home> homes = module.store().homes(target.getUUID());
        if (homes.isEmpty()) {
            CommandsUtil.success(source, module.messages().getColored("commands.homes.target_none",
                    target.getGameProfile().getName()));
            return 1;
        }
        CommandsUtil.success(source, module.messages().getColored("commands.homes.target_list",
                target.getGameProfile().getName(), homes.size()));
        for (CommandsStore.Home home : homes) {
            CommandsUtil.success(source, "- " + home.name() + " @ " + home.world());
        }
        return 1;
    }

    private static int warp(CommandsModule module, CommandSourceStack source, String rawName) {
        if (!module.settings().warpsEnabled()) {
            CommandsUtil.fail(source, module.messages().getColored("commands.warps.disabled"));
            return 0;
        }
        ServerPlayer player = player(module, source);
        if (player == null || !ready(module, source)) {
            return 0;
        }
        Optional<CommandsStore.Warp> warp = module.store().warp(rawName.toLowerCase(Locale.ROOT));
        if (warp.isEmpty()) {
            CommandsUtil.fail(source, module.messages().getColored("commands.warps.not_found", rawName));
            return 0;
        }
        CommandsStore.Warp value = warp.get();
        if (value.permission() != null && !source.hasPermission(2)
                && !source.getServer().getPlayerList().getPlayer(player.getUUID())
                .hasPermissions(2)) {
            CommandsUtil.fail(source, module.messages().getColored("commands.warps.no_permission"));
            return 0;
        }
        ServerLevel level = CommandsUtil.level(source, value.world());
        if (level == null) {
            CommandsUtil.fail(source, module.messages().getColored("commands.world_not_loaded", value.world()));
            return 0;
        }
        if (!module.settings().warpsCrossWorld() && !CommandsUtil.sameLevel(player, level)) {
            CommandsUtil.fail(source, module.messages().getColored("commands.warps.cross_world_disabled"));
            return 0;
        }
        module.teleport().request(player, level, value.x(), value.y(), value.z(), value.yaw(), value.pitch(),
                "warp", module.settings().warpWarmup(), module.settings().warpCooldown(), true);
        return 1;
    }

    private static int listWarps(CommandsModule module, CommandSourceStack source) {
        if (!module.settings().warpsEnabled()) {
            CommandsUtil.fail(source, module.messages().getColored("commands.warps.disabled"));
            return 0;
        }
        if (!ready(module, source)) {
            return 0;
        }
        List<CommandsStore.Warp> warps = module.store().warps();
        if (warps.isEmpty()) {
            CommandsUtil.success(source, module.messages().getColored("commands.warps.none"));
            return 1;
        }
        CommandsUtil.success(source, module.messages().getColored("commands.warps.list", warps.size()));
        for (CommandsStore.Warp warp : warps) {
            CommandsUtil.success(source, "- " + warp.name() + " @ " + warp.world());
        }
        return 1;
    }

    private static int setWarp(CommandsModule module, CommandSourceStack source, String rawName) {
        ServerPlayer player = player(module, source);
        if (player == null || !ready(module, source)) {
            return 0;
        }
        String name = rawName.toLowerCase(Locale.ROOT);
        if (!name.matches("[a-z0-9_-]{1,32}")) {
            CommandsUtil.fail(source, module.messages().getColored("commands.warps.name_invalid"));
            return 0;
        }
        module.store().setWarp(new CommandsStore.Warp(
                name,
                player.serverLevel().dimension().location().toString(),
                player.getX(), player.getY(), player.getZ(),
                player.getYRot(), player.getXRot(), null), player.getUUID());
        CommandsUtil.success(source, module.messages().getColored("commands.warps.set", name));
        return 1;
    }

    private static int delWarp(CommandsModule module, CommandSourceStack source, String rawName) {
        if (!ready(module, source)) {
            return 0;
        }
        String name = rawName.toLowerCase(Locale.ROOT);
        if (module.store().warp(name).isEmpty()) {
            CommandsUtil.fail(source, module.messages().getColored("commands.warps.not_found", rawName));
            return 0;
        }
        module.store().deleteWarp(name);
        CommandsUtil.success(source, module.messages().getColored("commands.warps.deleted", name));
        return 1;
    }

    private static int spawn(CommandsModule module, CommandSourceStack source) {
        if (!module.settings().spawnEnabled()) {
            CommandsUtil.fail(source, module.messages().getColored("commands.spawn.disabled"));
            return 0;
        }
        ServerPlayer player = player(module, source);
        if (player == null) {
            return 0;
        }
        ServerLevel level = player.serverLevel();
        BlockPos spawn = level.getSharedSpawnPos();
        module.teleport().request(player, level, spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5,
                0.0F, 0.0F, "spawn", module.settings().spawnWarmup(), module.settings().spawnCooldown(), true);
        return 1;
    }

    private static int tpa(CommandsModule module, CommandSourceStack source, String targetName, boolean here) {
        if (!module.settings().tpaEnabled()) {
            CommandsUtil.fail(source, module.messages().getColored("commands.tpa.disabled"));
            return 0;
        }
        ServerPlayer player = player(module, source);
        if (player == null) {
            return 0;
        }
        ServerPlayer target = CommandsUtil.online(source, targetName);
        if (target == null) {
            CommandsUtil.fail(source, module.messages().getColored("common.player_offline", targetName));
            return 0;
        }
        if (target == player) {
            CommandsUtil.fail(source, module.messages().getColored("commands.tpa.self"));
            return 0;
        }
        module.requestTpa(player, target, here);
        return 1;
    }

    private static int tpaAccept(CommandsModule module, CommandSourceStack source, String expectedFrom) {
        ServerPlayer player = player(module, source);
        if (player == null) {
            return 0;
        }
        module.acceptTpa(player, expectedFrom);
        return 1;
    }

    private static int tpaDeny(CommandsModule module, CommandSourceStack source, String expectedFrom) {
        ServerPlayer player = player(module, source);
        if (player == null) {
            return 0;
        }
        module.denyTpa(player, expectedFrom);
        return 1;
    }

    private static int back(CommandsModule module, CommandSourceStack source) {
        if (!module.settings().backEnabled()) {
            CommandsUtil.fail(source, module.messages().getColored("commands.back.disabled"));
            return 0;
        }
        ServerPlayer player = player(module, source);
        if (player == null || !ready(module, source)) {
            return 0;
        }
        Optional<CommandsStore.Back> back = module.store().back(player.getUUID());
        if (back.isEmpty()) {
            CommandsUtil.fail(source, module.messages().getColored("commands.back.none"));
            return 0;
        }
        CommandsStore.Back value = back.get();
        ServerLevel level = CommandsUtil.level(source, value.world());
        if (level == null) {
            CommandsUtil.fail(source, module.messages().getColored("commands.world_not_loaded", value.world()));
            return 0;
        }
        module.teleport().request(player, level, value.x(), value.y(), value.z(), value.yaw(), value.pitch(),
                "back", 0, 0, false);
        return 1;
    }

    private static int rtp(CommandsModule module, CommandSourceStack source) {
        if (!module.settings().rtpEnabled()) {
            CommandsUtil.fail(source, module.messages().getColored("commands.rtp.disabled"));
            return 0;
        }
        ServerPlayer player = player(module, source);
        if (player == null) {
            return 0;
        }
        BlockPos pos = CommandsUtil.randomSafeLoaded(player.serverLevel(),
                player.getX(), player.getZ(),
                module.settings().rtpMinRange(), module.settings().rtpMaxRange());
        if (pos == null) {
            CommandsUtil.fail(source, module.messages().getColored("commands.rtp.no_safe"));
            return 0;
        }
        module.teleport().request(player, player.serverLevel(), pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5,
                0.0F, 0.0F, "rtp", 0, module.settings().rtpCooldown(), true);
        return 1;
    }

    private static int top(CommandsModule module, CommandSourceStack source) {
        if (!module.settings().topEnabled()) {
            CommandsUtil.fail(source, module.messages().getColored("commands.top.disabled"));
            return 0;
        }
        ServerPlayer player = player(module, source);
        if (player == null) {
            return 0;
        }
        BlockPos pos = CommandsUtil.safeTop(player.serverLevel(),
                player.blockPosition().getX(), player.blockPosition().getZ());
        if (pos == null) {
            CommandsUtil.fail(source, module.messages().getColored("commands.top.none"));
            return 0;
        }
        module.teleport().request(player, player.serverLevel(), pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5,
                0.0F, 0.0F, "top", 0, 0, true);
        return 1;
    }

    private static int jump(CommandsModule module, CommandSourceStack source) {
        if (!module.settings().jumpEnabled()) {
            CommandsUtil.fail(source, module.messages().getColored("commands.jump.disabled"));
            return 0;
        }
        ServerPlayer player = player(module, source);
        if (player == null) {
            return 0;
        }
        BlockPos pos = CommandsUtil.jumpTarget(player);
        if (pos == null) {
            CommandsUtil.fail(source, module.messages().getColored("commands.jump.none"));
            return 0;
        }
        module.teleport().request(player, player.serverLevel(), pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5,
                0.0F, 0.0F, "jump", 0, 0, true);
        return 1;
    }

    private static int whois(CommandsModule module, CommandSourceStack source, String targetName) {
        ServerPlayer player = targetName == null ? player(module, source) : CommandsUtil.online(source, targetName);
        if (player == null) {
            if (targetName != null) {
                CommandsUtil.fail(source, module.messages().getColored("common.player_offline", targetName));
            }
            return 0;
        }
        CommandsUtil.success(source, player.getGameProfile().getName() + " (" + player.getUUID() + ")");
        CommandsUtil.success(source, module.messages().getColored("commands.whois.dimension",
                player.serverLevel().dimension().location()));
        CommandsUtil.success(source, module.messages().getColored("commands.whois.position",
                player.getBlockX() + ", " + player.getBlockY() + ", " + player.getBlockZ()));
        CommandsUtil.success(source, module.messages().getColored("commands.whois.status",
                String.format("%.1f/%.1f", player.getHealth(), player.getMaxHealth()),
                player.connection.latency()));
        return 1;
    }

    private static int seen(CommandsModule module, CommandSourceStack source, String targetName) {
        if (!ready(module, source)) {
            return 0;
        }
        ServerPlayer online = CommandsUtil.online(source, targetName);
        UUID uuid = online != null ? online.getUUID()
                : source.getServer().getProfileCache().get(targetName).map(GameProfile::getId).orElse(null);
        if (uuid == null) {
            CommandsUtil.fail(source, module.messages().getColored("common.unknown_player", targetName));
            return 0;
        }
        Optional<CommandsStore.Seen> seen = module.store().seen(uuid);
        String name = online != null ? online.getGameProfile().getName() : targetName;
        if (seen.isEmpty()) {
            CommandsUtil.success(source, module.messages().getColored("commands.seen.none", name));
            return 1;
        }
        CommandsStore.Seen value = seen.get();
        CommandsUtil.success(source, module.messages().getColored("commands.seen.last",
                name, CommandsUtil.time(value.lastSeen(), module.messages().getColored("commands.time.never"))));
        CommandsUtil.success(source, module.messages().getColored("commands.seen.login_logout",
                CommandsUtil.time(value.lastLogin(), module.messages().getColored("commands.time.never")),
                CommandsUtil.time(value.lastLogout(), module.messages().getColored("commands.time.never"))));
        return 1;
    }

    private static int ping(CommandsModule module, CommandSourceStack source, String targetName) {
        ServerPlayer target = targetName == null ? player(module, source) : CommandsUtil.online(source, targetName);
        if (target == null) {
            if (targetName != null) {
                CommandsUtil.fail(source, module.messages().getColored("common.player_offline", targetName));
            }
            return 0;
        }
        CommandsUtil.success(source, module.messages().getColored("commands.ping",
                target.getGameProfile().getName(), target.connection.latency()));
        return 1;
    }

    private static int trash(CommandsModule module, CommandSourceStack source) {
        if (!module.settings().utilityTrash()) {
            CommandsUtil.fail(source, module.messages().getColored("commands.trash.disabled"));
            return 0;
        }
        ServerPlayer player = player(module, source);
        if (player == null) {
            return 0;
        }
        SimpleContainer container = new SimpleContainer(27);
        player.openMenu(new SimpleMenuProvider(
                (id, inv, p) -> ChestMenu.threeRows(id, inv, container),
                Component.literal(module.messages().getColored("commands.trash.title"))));
        return 1;
    }

    private static int workbench(CommandsModule module, CommandSourceStack source) {
        if (!module.settings().utilityWorkbench()) {
            CommandsUtil.fail(source, module.messages().getColored("commands.workbench.disabled"));
            return 0;
        }
        ServerPlayer player = player(module, source);
        if (player == null) {
            return 0;
        }
        player.openMenu(new SimpleMenuProvider(
                (id, inv, p) -> new CraftingMenu(id, inv),
                Component.translatable("container.crafting")));
        return 1;
    }

    private static int hat(CommandsModule module, CommandSourceStack source) {
        if (!module.settings().utilityHat()) {
            CommandsUtil.fail(source, module.messages().getColored("commands.hat.disabled"));
            return 0;
        }
        ServerPlayer player = player(module, source);
        if (player == null) {
            return 0;
        }
        ItemStack hand = player.getMainHandItem().copy();
        if (hand.isEmpty()) {
            CommandsUtil.fail(source, module.messages().getColored("commands.hand_empty"));
            return 0;
        }
        ItemStack oldHelmet = player.getItemBySlot(EquipmentSlot.HEAD).copy();
        player.setItemSlot(EquipmentSlot.HEAD, hand);
        if (oldHelmet.isEmpty()) {
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        } else {
            player.setItemInHand(InteractionHand.MAIN_HAND, oldHelmet);
        }
        CommandsUtil.success(source, module.messages().getColored("commands.hat.done"));
        return 1;
    }

    private static int more(CommandsModule module, CommandSourceStack source) {
        if (!module.settings().utilityMore()) {
            CommandsUtil.fail(source, module.messages().getColored("commands.more.disabled"));
            return 0;
        }
        ServerPlayer player = player(module, source);
        if (player == null) {
            return 0;
        }
        ItemStack stack = player.getMainHandItem();
        if (stack.isEmpty()) {
            CommandsUtil.fail(source, module.messages().getColored("commands.hand_empty"));
            return 0;
        }
        stack.setCount(stack.getMaxStackSize());
        player.getInventory().setChanged();
        CommandsUtil.success(source, module.messages().getColored("commands.more.done"));
        return 1;
    }

    private static int repair(CommandsModule module, CommandSourceStack source, boolean all) {
        if (!module.settings().utilityRepair()) {
            CommandsUtil.fail(source, module.messages().getColored("commands.repair.disabled"));
            return 0;
        }
        ServerPlayer player = player(module, source);
        if (player == null) {
            return 0;
        }
        int repaired = 0;
        if (all) {
            for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
                repaired += repairStack(player.getInventory().getItem(slot));
            }
        } else {
            repaired = repairStack(player.getMainHandItem());
        }
        player.getInventory().setChanged();
        if (repaired == 0) {
            CommandsUtil.fail(source, module.messages().getColored("commands.repair.none"));
            return 0;
        }
        CommandsUtil.success(source, module.messages().getColored("commands.repair.done", repaired));
        return 1;
    }

    private static int repairStack(ItemStack stack) {
        if (!stack.isEmpty() && stack.isDamageableItem() && stack.isDamaged()) {
            stack.setDamageValue(0);
            return 1;
        }
        return 0;
    }

    private static int tppos(CommandsModule module, CommandSourceStack source, String rawArgs) {
        ServerPlayer player = player(module, source);
        if (player == null) {
            return 0;
        }
        String[] parts = rawArgs.trim().split("\\s+");
        if (parts.length < 3 || parts.length > 6) {
            CommandsUtil.fail(source, module.messages().getColored("commands.tppos.usage"));
            return 0;
        }
        try {
            double x = Double.parseDouble(parts[0]);
            double y = Double.parseDouble(parts[1]);
            double z = Double.parseDouble(parts[2]);
            float yaw = parts.length >= 4 ? Float.parseFloat(parts[3]) : player.getYRot();
            float pitch = parts.length >= 5 ? Float.parseFloat(parts[4]) : player.getXRot();
            ServerLevel level = parts.length >= 6 ? CommandsUtil.level(source, parts[5]) : player.serverLevel();
            if (level == null) {
                CommandsUtil.fail(source, module.messages().getColored("commands.world_not_found", parts[5]));
                return 0;
            }
            module.teleport().request(player, level, x, y, z, yaw, pitch, "tppos", 0, 0, true);
            return 1;
        } catch (NumberFormatException ex) {
            CommandsUtil.fail(source, module.messages().getColored("commands.tppos.invalid"));
            return 0;
        }
    }

    private static int tphere(CommandsModule module, CommandSourceStack source, String targetName) {
        ServerPlayer player = player(module, source);
        if (player == null) {
            return 0;
        }
        ServerPlayer target = CommandsUtil.online(source, targetName);
        if (target == null) {
            CommandsUtil.fail(source, module.messages().getColored("common.player_offline", targetName));
            return 0;
        }
        module.teleport().request(target, player.serverLevel(),
                player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot(),
                "tphere", 0, 0, true);
        CommandsUtil.success(source, module.messages().getColored("commands.tphere.done",
                target.getGameProfile().getName()));
        return 1;
    }

    private static int fly(CommandsModule module, CommandSourceStack source, String targetName) {
        if (!module.settings().flyEnabled()) {
            CommandsUtil.fail(source, module.messages().getColored("commands.fly.disabled"));
            return 0;
        }
        ServerPlayer target = adminTarget(module, source, targetName);
        if (target == null) {
            return 0;
        }
        boolean enable = !target.getAbilities().mayfly;
        target.getAbilities().mayfly = enable;
        if (!enable) {
            target.getAbilities().flying = false;
        }
        target.onUpdateAbilities();
        CommandsUtil.success(source, module.messages().getColored(
                enable ? "commands.fly.on" : "commands.fly.off", target.getGameProfile().getName()));
        return 1;
    }

    private static int god(CommandsModule module, CommandSourceStack source, String targetName) {
        if (!module.settings().godEnabled()) {
            CommandsUtil.fail(source, module.messages().getColored("commands.god.disabled"));
            return 0;
        }
        ServerPlayer target = adminTarget(module, source, targetName);
        if (target == null) {
            return 0;
        }
        boolean enable = !target.isInvulnerable();
        target.setInvulnerable(enable);
        CommandsUtil.success(source, module.messages().getColored(
                enable ? "commands.god.on" : "commands.god.off", target.getGameProfile().getName()));
        return 1;
    }

    private static int heal(CommandsModule module, CommandSourceStack source, String targetName) {
        if (!module.settings().healEnabled()) {
            CommandsUtil.fail(source, module.messages().getColored("commands.heal.disabled"));
            return 0;
        }
        ServerPlayer target = adminTarget(module, source, targetName);
        if (target == null) {
            return 0;
        }
        target.setHealth(target.getMaxHealth());
        target.clearFire();
        CommandsUtil.success(source, module.messages().getColored("commands.heal.done",
                target.getGameProfile().getName()));
        return 1;
    }

    private static int feed(CommandsModule module, CommandSourceStack source, String targetName) {
        if (!module.settings().feedEnabled()) {
            CommandsUtil.fail(source, module.messages().getColored("commands.feed.disabled"));
            return 0;
        }
        ServerPlayer target = adminTarget(module, source, targetName);
        if (target == null) {
            return 0;
        }
        target.getFoodData().setFoodLevel(20);
        target.getFoodData().setSaturation(5.0F);
        CommandsUtil.success(source, module.messages().getColored("commands.feed.done",
                target.getGameProfile().getName()));
        return 1;
    }

    private static int speed(CommandsModule module, CommandSourceStack source,
                             boolean flying, int value, String targetName) {
        if (!module.settings().speedEnabled()) {
            CommandsUtil.fail(source, module.messages().getColored("commands.speed.disabled"));
            return 0;
        }
        ServerPlayer target = adminTarget(module, source, targetName);
        if (target == null) {
            return 0;
        }
        var attribute = target.getAttribute(flying ? Attributes.FLYING_SPEED : Attributes.MOVEMENT_SPEED);
        if (attribute == null) {
            CommandsUtil.fail(source, module.messages().getColored("commands.speed.failed"));
            return 0;
        }
        attribute.setBaseValue((flying ? 0.05 : 0.1) * value);
        target.onUpdateAbilities();
        CommandsUtil.success(source, module.messages().getColored("commands.speed.set",
                target.getGameProfile().getName(),
                module.messages().getColored(flying ? "commands.speed.flying" : "commands.speed.walking"), value));
        return 1;
    }

    private static CompletableFuture<Suggestions> suggestHomes(CommandsModule module,
                                                          CommandSourceStack source,
                                                          SuggestionsBuilder builder) {
        ServerPlayer player = source.getPlayer();
        if (player == null || !module.ready().isDone()) {
            return builder.buildFuture();
        }
        for (CommandsStore.Home home : module.store().homes(player.getUUID())) {
            builder.suggest(home.name());
        }
        return builder.buildFuture();
    }

    private static CompletableFuture<Suggestions> suggestWarps(CommandsModule module,
                                                              CommandSourceStack source,
                                                              SuggestionsBuilder builder) {
        if (!module.ready().isDone()) {
            return builder.buildFuture();
        }
        for (CommandsStore.Warp warp : module.store().warps()) {
            builder.suggest(warp.name());
        }
        return builder.buildFuture();
    }

    private static CompletableFuture<Suggestions> suggestPlayers(CommandSourceStack source,
                                                                SuggestionsBuilder builder) {
        for (ServerPlayer player : source.getServer().getPlayerList().getPlayers()) {
            builder.suggest(player.getGameProfile().getName());
        }
        return builder.buildFuture();
    }

    private static CompletableFuture<Suggestions> suggestPendingTpa(CommandsModule module,
                                                                   CommandSourceStack source,
                                                                   SuggestionsBuilder builder) {
        ServerPlayer player = source.getPlayer();
        if (player != null) {
            String sender = module.pendingTpaSender(player.getUUID());
            if (sender != null) {
                builder.suggest(sender);
            }
        }
        return builder.buildFuture();
    }

    private static ServerPlayer adminTarget(CommandsModule module, CommandSourceStack source, String targetName) {
        if (targetName == null) {
            return player(module, source);
        }
        ServerPlayer target = CommandsUtil.online(source, targetName);
        if (target == null) {
            CommandsUtil.fail(source, module.messages().getColored("common.player_offline", targetName));
        }
        return target;
    }
}