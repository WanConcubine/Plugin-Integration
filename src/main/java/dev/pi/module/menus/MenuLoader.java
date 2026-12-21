package dev.pi.module.menus;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class MenuLoader {

    private static final Logger LOG = LoggerFactory.getLogger("pi.menus");
    private static final Yaml YAML = new Yaml(new SafeConstructor(new LoaderOptions()));
    private static final Set<String> RESERVED_IDS = Set.of("item");

    private MenuLoader() {
    }

    public static Map<String, MenuDefinition> load(Path directory, int defaultSize, String language) {
        createDefaults(directory, language);
        Map<String, MenuDefinition> menus = new LinkedHashMap<>();
        try (var files = Files.list(directory)) {
            files.filter(path -> path.getFileName().toString().endsWith(".yml"))
                    .sorted()
                    .forEach(path -> {
                        MenuDefinition definition = loadFile(path, defaultSize);
                        if (definition != null) {
                            menus.put(definition.id(), definition);
                        }
                    });
        } catch (IOException ex) {
            LOG.error("failed to list menus in {}", directory, ex);
        }
        return menus;
    }

    private static MenuDefinition loadFile(Path file, int defaultSize) {
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            Object loaded = YAML.load(reader);
            if (!(loaded instanceof Map<?, ?> map)) {
                LOG.warn("menu file {} is not a mapping", file);
                return null;
            }
            String fileName = file.getFileName().toString();
            String fallbackId = fileName.substring(0, fileName.length() - 4).toLowerCase(Locale.ROOT);
            String id = string(map.get("id"), fallbackId).toLowerCase(Locale.ROOT);
            if (RESERVED_IDS.contains(id)) {
                LOG.warn("menu file {} uses reserved id '{}'; skipped", file, id);
                return null;
            }
            String title = string(map.get("title"), id);
            int size = clampSize(integer(map.get("size"), defaultSize));
            String permission = optionalString(map.get("permission"));
            String openSound = optionalString(map.get("open_sound"));

            List<MenuItemDefinition> items = new ArrayList<>();
            Object itemsNode = map.get("items");
            if (itemsNode instanceof Map<?, ?> itemMap) {
                for (Map.Entry<?, ?> entry : itemMap.entrySet()) {
                    if (entry.getValue() instanceof Map<?, ?> rawItem) {
                        MenuItemDefinition item = parseItem(String.valueOf(entry.getKey()), rawItem, size);
                        if (item != null) {
                            items.add(item);
                        }
                    }
                }
            }
            return new MenuDefinition(id, title, size, permission, openSound, List.copyOf(items));
        } catch (Exception ex) {
            LOG.error("failed to load menu {}", file, ex);
            return null;
        }
    }

    private static MenuItemDefinition parseItem(String key, Map<?, ?> raw, int size) {
        int slot = integer(raw.get("slot"), -1);
        if (slot < 0 || slot >= size) {
            LOG.warn("menu item {} has invalid slot {}", key, slot);
            return null;
        }
        String material = string(raw.get("material"), "minecraft:stone");
        String name = string(raw.get("name"), key);
        List<String> lore = stringList(raw.get("lore"));
        int amount = Math.max(1, Math.min(64, integer(raw.get("amount"), 1)));

        List<MenuItemDefinition.MenuAction> actions = new ArrayList<>();
        if (raw.get("actions") instanceof List<?> actionList) {
            for (Object node : actionList) {
                if (node instanceof Map<?, ?> map) {
                    String type = string(map.get("type"), "");
                    actions.add(new MenuItemDefinition.MenuAction(
                            type,
                            optionalString(map.get("command")),
                            optionalString(map.get("menu")),
                            optionalString(map.get("message")),
                            optionalString(map.get("sound")),
                            number(map.get("volume"), 1.0F),
                            number(map.get("pitch"), 1.0F)
                    ));
                }
            }
        }

        List<MenuItemDefinition.MenuCondition> conditions = new ArrayList<>();
        if (raw.get("conditions") instanceof List<?> conditionList) {
            for (Object node : conditionList) {
                if (node instanceof Map<?, ?> map) {
                    conditions.add(new MenuItemDefinition.MenuCondition(
                            string(map.get("type"), ""),
                            optionalString(map.get("node")),
                            optionalString(map.get("placeholder")),
                            optionalString(map.get("operator")),
                            optionalString(map.get("value"))
                    ));
                }
            }
        }
        return new MenuItemDefinition(slot, material, name, lore, amount,
                List.copyOf(actions), List.copyOf(conditions));
    }

    private static void createDefaults(Path directory, String language) {
        try {
            Files.createDirectories(directory);
            Path main = directory.resolve("main.yml");
            if (Files.exists(main)) {
                return;
            }
            String content = loadDefaultMenu(language);
            if (content == null) {
                return;
            }
            Files.writeString(main, content, StandardCharsets.UTF_8);
        } catch (IOException ex) {
            LOG.error("failed to create default menu directory {}", directory, ex);
        }
    }

    private static String loadDefaultMenu(String language) {
        String lang = "zh_cn".equalsIgnoreCase(language) ? "zh_cn" : "en_us";
        ClassLoader loader = MenuLoader.class.getClassLoader();
        InputStream stream = loader.getResourceAsStream("assets/pi/defaults/" + lang + "/menu-main.yml");
        if (stream == null && !"zh_cn".equals(lang)) {
            stream = loader.getResourceAsStream("assets/pi/defaults/zh_cn/menu-main.yml");
        }
        if (stream == null) {
            LOG.warn("missing default menu template for {}", lang);
            return null;
        }
        try (InputStream input = stream) {
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            LOG.error("failed to read default menu template", ex);
            return null;
        }
    }

    private static int clampSize(int size) {
        int clamped = Math.max(9, Math.min(54, size));
        return clamped - (clamped % 9 == 0 ? 0 : clamped % 9) + (clamped % 9 == 0 ? 0 : 9);
    }

    private static String string(Object value, String fallback) {
        return value == null ? fallback : String.valueOf(value);
    }

    private static String optionalString(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static int integer(Object value, int fallback) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        try {
            return value == null ? fallback : Integer.parseInt(value.toString());
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private static float number(Object value, float fallback) {
        if (value instanceof Number number) {
            return number.floatValue();
        }
        try {
            return value == null ? fallback : Float.parseFloat(value.toString());
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private static List<String> stringList(Object value) {
        if (value instanceof List<?> list) {
            return list.stream().map(String::valueOf).toList();
        }
        return List.of();
    }
}