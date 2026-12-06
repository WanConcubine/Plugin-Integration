package dev.pi.module.worlds;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

public final class WorldsConfig {

    private static final Logger LOG = LoggerFactory.getLogger("pi.worlds.config");

    private final Path file;
    private final Map<String, Map<String, String>> rules = new LinkedHashMap<>();

    private WorldsConfig(Path file) {
        this.file = file;
    }

    public static WorldsConfig load(Path file) {
        WorldsConfig config = new WorldsConfig(file);
        config.read();
        return config;
    }

    public void read() {
        rules.clear();
        if (!Files.exists(file)) {
            return;
        }
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            Object loaded = new Yaml(new SafeConstructor(new LoaderOptions())).load(reader);
            if (!(loaded instanceof Map<?, ?> root)) {
                LOG.warn("worlds config {} is not a mapping", file);
                return;
            }
            if (root.get("rules") instanceof Map<?, ?> ruleMap) {
                for (Map.Entry<?, ?> entry : ruleMap.entrySet()) {
                    if (entry.getValue() instanceof Map<?, ?> raw) {
                        Map<String, String> values = new LinkedHashMap<>();
                        raw.forEach((key, value) -> values.put(String.valueOf(key),
                                value == null ? "" : String.valueOf(value)));
                        rules.put(String.valueOf(entry.getKey()), values);
                    }
                }
            }
        } catch (Exception ex) {
            LOG.error("failed to read worlds config {}", file, ex);
        }
    }

    public void save() {
        Map<String, Object> root = new LinkedHashMap<>();
        Map<String, Object> ruleMap = new LinkedHashMap<>();
        rules.forEach((dimension, values) -> ruleMap.put(dimension, new LinkedHashMap<>(values)));
        root.put("rules", ruleMap);
        try {
            Files.createDirectories(file.getParent());
            try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                new Yaml(new SafeConstructor(new LoaderOptions())).dump(root, writer);
            }
        } catch (IOException ex) {
            LOG.warn("failed to persist worlds config {}", file, ex);
        }
    }

    public Map<String, String> rules(String dimension) {
        return Map.copyOf(rules.getOrDefault(dimension, Map.of()));
    }

    public Map<String, Map<String, String>> allRules() {
        Map<String, Map<String, String>> copy = new LinkedHashMap<>();
        rules.forEach((key, value) -> copy.put(key, Map.copyOf(value)));
        return copy;
    }

    public void setRule(String dimension, String rule, String value) {
        rules.computeIfAbsent(dimension, ignored -> new LinkedHashMap<>()).put(rule, value);
    }

    public void resetRule(String dimension, String rule) {
        Map<String, String> values = rules.get(dimension);
        if (values == null) {
            return;
        }
        values.remove(rule);
        if (values.isEmpty()) {
            rules.remove(dimension);
        }
    }

    public void clearRules(String dimension) {
        rules.remove(dimension);
    }
}