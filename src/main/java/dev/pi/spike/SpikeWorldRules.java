package dev.pi.spike;

import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class SpikeWorldRules {

    private static final Map<Level, GameRules> RULES = new ConcurrentHashMap<>();
    private static final Map<Level, Set<String>> OVERRIDES = new ConcurrentHashMap<>();

    private SpikeWorldRules() {
    }

    public static GameRules rulesFor(Level level) {
        return RULES.get(level);
    }

    public static void attach(MinecraftServer server, Level level, boolean keepInventory) {
        GameRules copy = new GameRules();
        GameRules global = server.getGameRules();
        copyAll(server, global, copy);
        copy.getRule(GameRules.RULE_KEEPINVENTORY).set(keepInventory, server);
        RULES.put(level, copy);
        OVERRIDES.put(level, Set.of("keepinventory"));
    }

    public static void detach(Level level) {
        RULES.remove(level);
        OVERRIDES.remove(level);
    }

    public static void sync(MinecraftServer server) {
        GameRules global = server.getGameRules();
        RULES.forEach((level, rules) -> {
            Set<String> overrides = OVERRIDES.getOrDefault(level, Set.of());
            forEachRule((name, key) -> {
                if (overrides.contains(name)) {
                    return;
                }
                copyValue(server, global, rules, key);
            });
        });
    }

    public static String info(MinecraftServer server, Level level) {
        GameRules rules = level.getGameRules();
        return "level=" + level.dimension().location()
                + " rulesHash=" + System.identityHashCode(rules)
                + " attached=" + RULES.containsKey(level)
                + " keepInventory=" + rules.getBoolean(GameRules.RULE_KEEPINVENTORY)
                + " globalKeepInventory=" + server.getGameRules().getBoolean(GameRules.RULE_KEEPINVENTORY)
                + " doDaylightCycle=" + rules.getBoolean(GameRules.RULE_DAYLIGHT)
                + " globalDoDaylightCycle=" + server.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void copyAll(MinecraftServer server, GameRules source, GameRules target) {
        forEachRule((name, key) -> copyValue(server, source, target, key));
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void copyValue(MinecraftServer server, GameRules source, GameRules target, GameRules.Key key) {
        GameRules.Value from = source.getRule(key);
        GameRules.Value to = target.getRule(key);
        to.setFrom(from, server);
    }

    @SuppressWarnings("unchecked")
    private static void forEachRule(RuleConsumer consumer) {
        for (Field field : GameRules.class.getDeclaredFields()) {
            if (!Modifier.isStatic(field.getModifiers())
                    || !GameRules.Key.class.isAssignableFrom(field.getType())) {
                continue;
            }
            try {
                field.setAccessible(true);
                GameRules.Key<?> key = (GameRules.Key<?>) field.get(null);
                consumer.accept(field.getName().replace("RULE_", "").toLowerCase(), key);
            } catch (IllegalAccessException ignored) {
                // best-effort spike
            }
        }
    }

    @FunctionalInterface
    private interface RuleConsumer {
        void accept(String name, GameRules.Key<?> key);
    }
}