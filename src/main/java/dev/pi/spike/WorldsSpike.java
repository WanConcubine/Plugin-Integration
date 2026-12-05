package dev.pi.spike;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.progress.ChunkProgressListener;
import net.minecraft.world.RandomSequences;
import net.minecraft.world.level.CustomSpawner;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.DerivedLevelData;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.level.storage.ServerLevelData;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.stream.Stream;

public final class WorldsSpike {

    private static final Logger LOG = LoggerFactory.getLogger("pi.spike.worlds");
    private static final Field LEVELS = field("levels");
    private static final Field STORAGE = field("storageSource");
    private static final Field EXECUTOR = field("executor");

    private WorldsSpike() {
    }

    public static ResourceKey<Level> key(String name) {
        return ResourceKey.create(Registries.DIMENSION,
                ResourceLocation.fromNamespaceAndPath("pi", "spike_" + name));
    }

    public static ServerLevel create(MinecraftServer server, String name) {
        ResourceKey<Level> key = key(name);
        ServerLevel existing = server.getLevel(key);
        if (existing != null) {
            return existing;
        }
        Registry<LevelStem> stems = server.registryAccess().registryOrThrow(Registries.LEVEL_STEM);
        LevelStem overworldStem = stems.getOrThrow(LevelStem.OVERWORLD);
        LevelStem stem = new LevelStem(overworldStem.type(), overworldStem.generator());
        ServerLevelData levelData = new DerivedLevelData(server.getWorldData(),
                server.getWorldData().overworldData());
        long seed = server.overworld().getSeed() ^ name.hashCode();
        ChunkProgressListener listener = new ChunkProgressListener() {
            @Override
            public void updateSpawnPos(net.minecraft.world.level.ChunkPos spawnPos) {
            }

            @Override
            public void onStatusChange(net.minecraft.world.level.ChunkPos chunkPos, ChunkStatus status) {
            }

            @Override
            public void start() {
            }

            @Override
            public void stop() {
            }
        };
        try {
            ServerLevel level = new ServerLevel(server, executor(server), storage(server), levelData, key, stem,
                    listener, false, seed, List.<CustomSpawner>of(), true, new RandomSequences(seed));
            levels(server).put(key, level);
            server.getPlayerList().addWorldborderListener(level);
            level.setDefaultSpawnPos(new BlockPos(0, 100, 0), 0.0F);
            LOG.info("spike: created level {} at {}", key.location(), level);
            return level;
        } catch (RuntimeException ex) {
            throw new IllegalStateException("runtime level create failed: " + ex.getMessage(), ex);
        }
    }

    public static boolean unload(MinecraftServer server, String name) {
        ResourceKey<Level> key = key(name);
        ServerLevel level = server.getLevel(key);
        if (level == null) {
            return false;
        }
        ServerLevel fallback = server.overworld();
        BlockPos spawn = fallback.getSharedSpawnPos();
        for (ServerPlayer player : List.copyOf(level.players())) {
            player.teleportTo(fallback, spawn.getX() + 0.5, spawn.getY() + 1.0, spawn.getZ() + 0.5,
                    player.getYRot(), player.getXRot());
        }
        level.save(null, true, false);
        levels(server).remove(key);
        try {
            level.close();
        } catch (IOException ex) {
            LOG.error("spike: failed to close level {}", key.location(), ex);
        }
        LOG.info("spike: unloaded level {} (remaining levels={})", key.location(), levels(server).size());
        return true;
    }

    public static boolean delete(MinecraftServer server, String name) {
        ResourceKey<Level> key = key(name);
        unload(server, name);
        Path directory = storage(server).getDimensionPath(key);
        if (!Files.exists(directory)) {
            return false;
        }
        try (Stream<Path> paths = Files.walk(directory)) {
            paths.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ex) {
                    LOG.warn("spike: failed to delete {}", path, ex);
                }
            });
        } catch (IOException ex) {
            LOG.error("spike: failed to walk {}", directory, ex);
            return false;
        }
        LOG.info("spike: deleted level data {}", directory);
        return true;
    }

    public static ServerLevel teleport(ServerPlayer player, String name) {
        MinecraftServer server = player.getServer();
        ServerLevel level = create(server, name);
        BlockPos spawn = level.getSharedSpawnPos();
        int x = spawn.getX();
        int z = spawn.getZ();
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) + 1;
        player.teleportTo(level, x + 0.5, y, z + 0.5, player.getYRot(), player.getXRot());
        return level;
    }

    public static String rulesInfo(MinecraftServer server, String name) {
        ServerLevel level = create(server, name);
        return SpikeWorldRules.info(server, level);
    }

    public static void attachRules(MinecraftServer server, String name, boolean keepInventory) {
        ServerLevel level = create(server, name);
        SpikeWorldRules.attach(server, level, keepInventory);
    }

    public static void resetRules(MinecraftServer server, String name) {
        ServerLevel level = server.getLevel(key(name));
        if (level != null) {
            SpikeWorldRules.detach(level);
        }
    }

    public static String list(MinecraftServer server) {
        StringBuilder builder = new StringBuilder();
        for (ServerLevel level : server.getAllLevels()) {
            builder.append(level.dimension().location())
                    .append(" loaded=true")
                    .append(" rulesHash=")
                    .append(System.identityHashCode(level.getGameRules()))
                    .append('\n');
        }
        return builder.toString();
    }

    @SuppressWarnings("unchecked")
    private static Map<ResourceKey<Level>, ServerLevel> levels(MinecraftServer server) {
        try {
            return (Map<ResourceKey<Level>, ServerLevel>) LEVELS.get(server);
        } catch (IllegalAccessException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static LevelStorageSource.LevelStorageAccess storage(MinecraftServer server) {
        try {
            return (LevelStorageSource.LevelStorageAccess) STORAGE.get(server);
        } catch (IllegalAccessException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static Executor executor(MinecraftServer server) {
        try {
            return (Executor) EXECUTOR.get(server);
        } catch (IllegalAccessException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static Field field(String name) {
        try {
            Field field = MinecraftServer.class.getDeclaredField(name);
            field.setAccessible(true);
            return field;
        } catch (ReflectiveOperationException ex) {
            throw new ExceptionInInitializerError(ex);
        }
    }
}