package dev.pi.module.worlds;

import dev.pi.api.event.PiWorldRuleChangeEvent;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class WorldRulesService {

    private static final Logger LOG = LoggerFactory.getLogger("pi.worlds.rules");
    private static final Map<String, RuleDef> RULE_DEFS = new LinkedHashMap<>();
    private static final Map<ResourceKey<Level>, Attachment> ATTACHMENTS = new ConcurrentHashMap<>();
    private static volatile boolean enabled;

    static {
        for (Field field : GameRules.class.getDeclaredFields()) {
            if (!Modifier.isStatic(field.getModifiers())
                    || !GameRules.Key.class.isAssignableFrom(field.getType())) {
                continue;
            }
            try {
                field.setAccessible(true);
                GameRules.Key<?> key = (GameRules.Key<?>) field.get(null);
                String name = field.getName().substring("RULE_".length()).toLowerCase();
                RULE_DEFS.put(name, new RuleDef(name, key));
            } catch (IllegalAccessException ex) {
                LOG.warn("failed to read gamerule key {}", field.getName(), ex);
            }
        }
    }

    private WorldRulesService() {
    }

    public static void setEnabled(boolean value) {
        enabled = value;
        if (!value) {
            ATTACHMENTS.clear();
        }
    }

    public static boolean enabled() {
        return enabled;
    }

    public static GameRules rulesFor(Level level) {
        if (!enabled) {
            return null;
        }
        Attachment attachment = ATTACHMENTS.get(level.dimension());
        return attachment == null ? null : attachment.rules();
    }

    public static void apply(MinecraftServer server, Map<String, Map<String, String>> configured) {
        ATTACHMENTS.clear();
        configured.forEach((dimension, rules) -> {
            if (rules.isEmpty()) {
                return;
            }
            ResourceLocation id = ResourceLocation.tryParse(dimension);
            if (id == null) {
                LOG.warn("invalid dimension key in worlds rules: {}", dimension);
                return;
            }
            ResourceKey<Level> key = ResourceKey.create(Registries.DIMENSION, id);
            attach(server, key, rules);
        });
    }

    public static void attach(MinecraftServer server, ResourceKey<Level> key, Map<String, String> overrides) {
        GameRules rules = new GameRules();
        copyAll(server, server.getGameRules(), rules);
        Map<String, String> normalized = new LinkedHashMap<>();
        overrides.forEach((name, value) -> {
            RuleDef def = RULE_DEFS.get(name.toLowerCase());
            if (def == null) {
                LOG.warn("unknown gamerule '{}' for {}", name, key.location());
                return;
            }
            if (assign(server, rules, def, value)) {
                normalized.put(def.name(), value);
            }
        });
        if (normalized.isEmpty()) {
            ATTACHMENTS.remove(key);
            return;
        }
        ATTACHMENTS.put(key, new Attachment(rules, Set.copyOf(normalized.keySet())));
        LOG.info("attached {} rule override(s) to {}", normalized.size(), key.location());
    }

    public static boolean setRule(MinecraftServer server, ResourceKey<Level> key, String rule, String value) {
        return setRule(server, key, rule, value, null);
    }

    public static boolean setRule(MinecraftServer server, ResourceKey<Level> key, String rule,
                                  String value, UUID actor) {
        RuleDef def = RULE_DEFS.get(rule.toLowerCase());
        if (def == null) {
            return false;
        }
        String oldValue = serialize(effective(server, key), def);
        PiWorldRuleChangeEvent event = new PiWorldRuleChangeEvent(
                key.location().toString(), def.name(), oldValue, value, actor);
        NeoForge.EVENT_BUS.post(event);
        if (event.isCanceled()) {
            return false;
        }
        Attachment attachment = ATTACHMENTS.get(key);
        Map<String, String> overrides = new LinkedHashMap<>();
        if (attachment != null) {
            attachment.overrides().forEach(name -> overrides.put(name, ""));
        }
        GameRules rules;
        if (attachment == null) {
            rules = new GameRules();
            copyAll(server, server.getGameRules(), rules);
        } else {
            rules = attachment.rules();
        }
        if (!assign(server, rules, def, value)) {
            return false;
        }
        overrides.put(def.name(), value);
        ATTACHMENTS.put(key, new Attachment(rules, Set.copyOf(overrides.keySet())));
        return true;
    }

    public static boolean resetRule(MinecraftServer server, ResourceKey<Level> key, String rule) {
        return resetRule(server, key, rule, null);
    }

    public static boolean resetRule(MinecraftServer server, ResourceKey<Level> key, String rule, UUID actor) {
        Attachment attachment = ATTACHMENTS.get(key);
        if (attachment == null) {
            return false;
        }
        RuleDef def = RULE_DEFS.get(rule.toLowerCase());
        if (def == null) {
            return false;
        }
        String oldValue = serialize(attachment.rules(), def);
        String newValue = serialize(server.getGameRules(), def);
        PiWorldRuleChangeEvent event = new PiWorldRuleChangeEvent(
                key.location().toString(), def.name(), oldValue, newValue, actor);
        NeoForge.EVENT_BUS.post(event);
        if (event.isCanceled()) {
            return false;
        }
        Map<String, String> overrides = new LinkedHashMap<>();
        attachment.overrides().forEach(name -> overrides.put(name, ""));
        overrides.remove(def.name());
        copyValue(server, server.getGameRules(), attachment.rules(), def);
        if (overrides.isEmpty()) {
            ATTACHMENTS.remove(key);
        } else {
            ATTACHMENTS.put(key, new Attachment(attachment.rules(), Set.copyOf(overrides.keySet())));
        }
        return true;
    }

    public static void detach(ResourceKey<Level> key) {
        ATTACHMENTS.remove(key);
    }

    public static void detachAll() {
        ATTACHMENTS.clear();
    }

    public static void sync(MinecraftServer server) {
        if (!enabled) {
            return;
        }
        GameRules global = server.getGameRules();
        ATTACHMENTS.forEach((key, attachment) -> {
            for (RuleDef def : RULE_DEFS.values()) {
                if (attachment.overrides().contains(def.name())) {
                    continue;
                }
                copyValue(server, global, attachment.rules(), def);
            }
        });
    }

    public static List<RuleView> list(MinecraftServer server, ResourceKey<Level> key) {
        GameRules global = server.getGameRules();
        GameRules effective = effective(server, key);
        Attachment attachment = ATTACHMENTS.get(key);
        List<RuleView> rows = new ArrayList<>(RULE_DEFS.size());
        for (RuleDef def : RULE_DEFS.values()) {
            String globalValue = serialize(global, def);
            String effectiveValue = serialize(effective, def);
            String override = attachment == null ? "" : attachment.overrides().contains(def.name())
                    ? effectiveValue : "";
            rows.add(new RuleView(def.name(), globalValue, override, effectiveValue));
        }
        return rows;
    }

    public static GameRules effective(MinecraftServer server, ResourceKey<Level> key) {
        Attachment attachment = ATTACHMENTS.get(key);
        return attachment == null ? server.getGameRules() : attachment.rules();
    }

    public static Set<String> ruleNames() {
        return Set.copyOf(RULE_DEFS.keySet());
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void copyAll(MinecraftServer server, GameRules source, GameRules target) {
        for (RuleDef def : RULE_DEFS.values()) {
            copyValue(server, source, target, def);
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void copyValue(MinecraftServer server, GameRules source, GameRules target, RuleDef def) {
        GameRules.Value from = source.getRule((GameRules.Key) def.key());
        GameRules.Value to = target.getRule((GameRules.Key) def.key());
        if (!from.serialize().equals(to.serialize())) {
            to.setFrom(from, server);
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static boolean assign(MinecraftServer server, GameRules rules, RuleDef def, String raw) {
        try {
            GameRules.Value value = rules.getRule((GameRules.Key) def.key());
            if (value instanceof GameRules.BooleanValue bool) {
                if (!raw.equalsIgnoreCase("true") && !raw.equalsIgnoreCase("false")) {
                    return false;
                }
                bool.set(Boolean.parseBoolean(raw), server);
                return true;
            }
            if (value instanceof GameRules.IntegerValue integer) {
                integer.set(Integer.parseInt(raw.trim()), server);
                return true;
            }
        } catch (NumberFormatException ignored) {
            // invalid value
        }
        return false;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static String serialize(GameRules rules, RuleDef def) {
        GameRules.Value value = rules.getRule((GameRules.Key) def.key());
        return value.serialize();
    }

    private record RuleDef(String name, GameRules.Key<?> key) {
    }

    private record Attachment(GameRules rules, Set<String> overrides) {
    }

    public record RuleView(String name, String global, String override, String effective) {
    }
}