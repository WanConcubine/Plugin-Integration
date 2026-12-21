package dev.pi.core.config;

import dev.pi.api.PiLogger;
import dev.pi.api.module.ModuleConfig;
import dev.pi.api.module.ModuleMode;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ConfigService {

    private static final List<String> MODULE_IDS = List.of(
            "audit", "placeholders", "menus", "chat", "economy", "claims", "tools", "worlds", "auth"
    );

    private final Path directory;
    private final Path modulesFile;
    private final Path permissionsFile;
    private final PiLogger logger;
    private final Yaml yaml = new Yaml(new SafeConstructor(new LoaderOptions()));
    private final Map<String, ModuleMode> modes = new LinkedHashMap<>();
    private final Map<String, ModuleConfig> moduleConfigs = new HashMap<>();

    private boolean debug;
    private String language = "zh_cn";

    public ConfigService(Path directory, PiLogger logger) {
        this.directory = directory;
        this.modulesFile = directory.resolve("modules.yml");
        this.permissionsFile = directory.resolve("permissions.yml");
        this.logger = logger;
        try {
            Files.createDirectories(directory);
        } catch (IOException ex) {
            logger.error("failed to create config directory {}", directory, ex);
        }
        loadOrCreate();
        ensureModuleDefaults();
    }

    public Collection<String> knownModules() {
        return MODULE_IDS;
    }

    public ModuleMode mode(String id, ModuleMode fallback) {
        return modes.getOrDefault(id, fallback);
    }

    public void setMode(String id, ModuleMode mode) {
        if (!MODULE_IDS.contains(id)) {
            return;
        }
        modes.put(id, mode);
        writeModules();
    }

    public ModuleConfig moduleConfig(String id) {
        return moduleConfigs.computeIfAbsent(id, key -> {
            Path file = directory.resolve(key + ".yml");
            Map<String, Object> root = loadMap(file);
            return new YamlModuleConfig(root);
        });
    }

    public ModuleConfig permissionsConfig() {
        return new YamlModuleConfig(loadMap(permissionsFile));
    }

    public boolean debug() {
        return debug;
    }

    public String language() {
        return language;
    }

    public void reload() {
        moduleConfigs.clear();
        loadOrCreate();
    }

    private void loadOrCreate() {
        Map<String, Object> root = loadMap(modulesFile);
        Object modulesNode = root.get("modules");
        modes.clear();
        for (String id : MODULE_IDS) {
            ModuleMode mode = ModuleMode.AUTO;
            if (modulesNode instanceof Map<?, ?> modules) {
                Object raw = modules.get(id);
                if (raw != null) {
                    mode = ModuleMode.parse(raw.toString(), ModuleMode.AUTO);
                }
            }
            modes.put(id, mode);
        }
        Object debugNode = root.get("debug");
        debug = debugNode instanceof Boolean b ? b : Boolean.parseBoolean(String.valueOf(debugNode));
        Object languageNode = root.get("language");
        if (languageNode != null) {
            language = languageNode.toString();
        }
        if (!Files.exists(modulesFile)) {
            writeModules();
        }
    }

    private Map<String, Object> loadMap(Path file) {
        if (!Files.exists(file)) {
            return Map.of();
        }
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            Object loaded = yaml.load(reader);
            if (loaded instanceof Map<?, ?> map) {
                Map<String, Object> result = new LinkedHashMap<>();
                map.forEach((key, value) -> result.put(String.valueOf(key), value));
                return result;
            }
            return Map.of();
        } catch (Exception ex) {
            logger.error("failed to read config {}", file, ex);
            return Map.of();
        }
    }

    private void writeModules() {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("version", 1);

        Map<String, Object> modules = new LinkedHashMap<>();
        for (String id : MODULE_IDS) {
            modules.put(id, modes.getOrDefault(id, ModuleMode.AUTO).id());
        }
        root.put("modules", modules);

        Map<String, Object> commands = new LinkedHashMap<>();
        commands.put("aliases", true);
        commands.put("allow_conflicts", false);
        root.put("commands", commands);

        root.put("language", language);
        root.put("debug", debug);

        try (Writer writer = Files.newBufferedWriter(modulesFile, StandardCharsets.UTF_8)) {
            yaml.dump(root, writer);
        } catch (IOException ex) {
            logger.error("failed to write config {}", modulesFile, ex);
        }
    }

    private void ensureModuleDefaults() {
        for (String name : List.of("audit.yml", "placeholders.yml", "commands.yml", "economy.yml",
                "chat.yml", "permissions.yml", "claims.yml", "worlds.yml", "menus.yml", "tools.yml")) {
            writeDefaultIfMissing(name);
        }
    }

    private void writeDefaultIfMissing(String name) {
        Path file = directory.resolve(name);
        if (Files.exists(file)) {
            return;
        }
        String content = loadDefaultTemplate(name);
        if (content == null) {
            return;
        }
        try {
            Files.writeString(file, content, StandardCharsets.UTF_8);
        } catch (IOException ex) {
            logger.error("failed to write default {}", file, ex);
        }
    }

    private String loadDefaultTemplate(String name) {
        String lang = "zh_cn".equalsIgnoreCase(language) ? "zh_cn" : "en_us";
        ClassLoader loader = ConfigService.class.getClassLoader();
        InputStream stream = loader.getResourceAsStream("assets/pi/defaults/" + lang + "/" + name);
        if (stream == null && !"zh_cn".equals(lang)) {
            stream = loader.getResourceAsStream("assets/pi/defaults/zh_cn/" + name);
        }
        if (stream == null) {
            logger.warn("missing default config template {} for {}", name, lang);
            return null;
        }
        try (InputStream input = stream) {
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            logger.error("failed to read default config template {}", name, ex);
            return null;
        }
    }
}
