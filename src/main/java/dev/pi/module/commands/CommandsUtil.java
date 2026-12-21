package dev.pi.module.commands;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

public final class CommandsUtil {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss")
            .withZone(ZoneId.systemDefault());

    private CommandsUtil() {
    }

    public static ServerPlayer player(CommandSourceStack source) {
        return source.getPlayer();
    }

    public static void fail(CommandSourceStack source, String message) {
        source.sendFailure(Component.literal(message));
    }

    public static void success(CommandSourceStack source, String message) {
        source.sendSuccess(() -> Component.literal(message), false);
    }

    public static ServerPlayer online(CommandSourceStack source, String name) {
        return source.getServer().getPlayerList().getPlayerByName(name);
    }

    public static ServerLevel level(CommandSourceStack source, String world) {
        try {
            ResourceLocation location = ResourceLocation.parse(world);
            return source.getServer().getLevel(ResourceKey.create(Registries.DIMENSION, location));
        } catch (RuntimeException ex) {
            return null;
        }
    }

    public static boolean sameLevel(ServerPlayer player, ServerLevel level) {
        return player.serverLevel().dimension().equals(level.dimension());
    }

    public static boolean isSafe(ServerLevel level, BlockPos pos) {
        BlockState below = level.getBlockState(pos.below());
        BlockState at = level.getBlockState(pos);
        BlockState above = level.getBlockState(pos.above());
        return below.isFaceSturdy(level, pos.below(), Direction.UP)
                && at.isAir()
                && above.isAir()
                && level.getFluidState(pos).isEmpty()
                && level.getFluidState(pos.above()).isEmpty();
    }

    public static BlockPos safeTop(ServerLevel level, int x, int z) {
        level.getChunk(x >> 4, z >> 4);
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        BlockPos pos = new BlockPos(x, y, z);
        return isSafe(level, pos) ? pos : null;
    }

    public static BlockPos randomSafe(ServerLevel level, int minRange, int maxRange, int attempts) {
        int max = Math.max(minRange + 1, maxRange);
        for (int attempt = 0; attempt < attempts; attempt++) {
            int x = ThreadLocalRandom.current().nextInt(-max, max + 1);
            int z = ThreadLocalRandom.current().nextInt(-max, max + 1);
            if (Math.max(Math.abs(x), Math.abs(z)) < minRange) {
                continue;
            }
            BlockPos pos = new BlockPos(x, 0, z);
            if (!level.getWorldBorder().isWithinBounds(pos)) {
                continue;
            }
            BlockPos safe = safeTop(level, x, z);
            if (safe != null) {
                return safe;
            }
        }
        return null;
    }

    /**
     * Only inspects chunks that are already loaded; never generates chunks on the server thread.
     */
    public static BlockPos randomSafeLoaded(ServerLevel level,
                                            double centerX,
                                            double centerZ,
                                            int minRange,
                                            int maxRange) {
        int centerChunkX = ((int) Math.floor(centerX)) >> 4;
        int centerChunkZ = ((int) Math.floor(centerZ)) >> 4;
        int radiusChunks = Math.min(32, (maxRange >> 4) + 1);
        List<BlockPos> candidates = new ArrayList<>();
        for (int dx = -radiusChunks; dx <= radiusChunks; dx++) {
            for (int dz = -radiusChunks; dz <= radiusChunks; dz++) {
                int chunkX = centerChunkX + dx;
                int chunkZ = centerChunkZ + dz;
                if (level.getChunkSource().getChunkNow(chunkX, chunkZ) == null) {
                    continue;
                }
                int x = (chunkX << 4) + 8;
                int z = (chunkZ << 4) + 8;
                double distance = Math.hypot(x - centerX, z - centerZ);
                if (distance < minRange || distance > maxRange) {
                    continue;
                }
                if (!level.getWorldBorder().isWithinBounds(new BlockPos(x, 0, z))) {
                    continue;
                }
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                BlockPos safe = new BlockPos(x, y, z);
                if (isSafe(level, safe)) {
                    candidates.add(safe);
                }
            }
        }
        if (candidates.isEmpty()) {
            return null;
        }
        return candidates.get(ThreadLocalRandom.current().nextInt(candidates.size()));
    }

    public static BlockPos jumpTarget(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        BlockPos start = player.blockPosition();
        for (int offset = 1; offset <= 32; offset++) {
            BlockPos candidate = start.above(offset);
            if (isSafe(level, candidate)) {
                return candidate;
            }
        }
        return null;
    }

    public static String time(long epochMillis, String never) {
        return epochMillis <= 0 ? never : TIME.format(Instant.ofEpochMilli(epochMillis));
    }

    public static String formatSeconds(int seconds) {
        if (seconds >= 60) {
            return (seconds / 60) + "m" + (seconds % 60 == 0 ? "" : (seconds % 60) + "s");
        }
        return seconds + "s";
    }
}