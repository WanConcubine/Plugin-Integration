package dev.pi.module.economy;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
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
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

public final class ShopLoader {

    private static final Logger LOG = LoggerFactory.getLogger("pi.economy.shop");
    private static final Yaml YAML = new Yaml(new SafeConstructor(new LoaderOptions()));

    private ShopLoader() {
    }

    public static ShopDefinition load(Path file, int defaultSize, String defaultTitle, String language) {
        createDefault(file, language);
        if (!Files.exists(file)) {
            return new ShopDefinition(defaultTitle, defaultSize, Map.of());
        }
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            Object loaded = YAML.load(reader);
            if (!(loaded instanceof Map<?, ?> map)) {
                LOG.warn("shop file {} is not a mapping", file);
                return new ShopDefinition(defaultTitle, defaultSize, Map.of());
            }
            String title = string(map.get("title"), defaultTitle);
            int size = clampSize(integer(map.get("size"), defaultSize));
            Map<Integer, ShopItem> items = new LinkedHashMap<>();
            if (map.get("items") instanceof Map<?, ?> itemMap) {
                for (Map.Entry<?, ?> entry : itemMap.entrySet()) {
                    if (!(entry.getValue() instanceof Map<?, ?> raw)) {
                        continue;
                    }
                    ShopItem item = parseItem(String.valueOf(entry.getKey()), raw, size);
                    if (item != null) {
                        items.put(item.slot(), item);
                    }
                }
            }
            return new ShopDefinition(title, size, Map.copyOf(items));
        } catch (Exception ex) {
            LOG.error("failed to load shop {}", file, ex);
            return new ShopDefinition(defaultTitle, defaultSize, Map.of());
        }
    }

    private static ShopItem parseItem(String key, Map<?, ?> raw, int size) {
        int slot = integer(raw.get("slot"), -1);
        if (slot < 0 || slot >= size) {
            LOG.warn("shop item {} has invalid slot {}", key, slot);
            return null;
        }
        ResourceLocation location = ResourceLocation.tryParse(string(raw.get("material"), "minecraft:stone"));
        Optional<Item> item = location == null ? Optional.empty()
                : BuiltInRegistries.ITEM.getOptional(location);
        if (item.isEmpty()) {
            LOG.warn("shop item {} has unknown material {}", key, raw.get("material"));
            return null;
        }
        int amount = Math.max(1, Math.min(64, integer(raw.get("amount"), 1)));
        long buy = Math.max(0L, number(raw.get("buy"), 0L));
        long sell = Math.max(0L, number(raw.get("sell"), 0L));
        return new ShopItem(key.toLowerCase(java.util.Locale.ROOT), slot, item.get(), amount, buy, sell);
    }

    private static void createDefault(Path file, String language) {
        if (Files.exists(file)) {
            return;
        }
        String lang = "zh_cn".equalsIgnoreCase(language) ? "zh_cn" : "en_us";
        ClassLoader loader = ShopLoader.class.getClassLoader();
        InputStream stream = loader.getResourceAsStream("assets/pi/defaults/" + lang + "/shop.yml");
        if (stream == null && !"zh_cn".equals(lang)) {
            stream = loader.getResourceAsStream("assets/pi/defaults/zh_cn/shop.yml");
        }
        if (stream == null) {
            LOG.warn("missing default shop template for {}", lang);
            return;
        }
        try (InputStream input = stream) {
            Files.createDirectories(file.getParent());
            Files.writeString(file, new String(input.readAllBytes(), StandardCharsets.UTF_8), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            LOG.error("failed to create default shop {}", file, ex);
        }
    }

    private static String string(Object value, String fallback) {
        return value == null ? fallback : String.valueOf(value);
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

    private static long number(Object value, long fallback) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        try {
            return value == null ? fallback : Long.parseLong(value.toString());
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private static int clampSize(int size) {
        int clamped = Math.max(9, Math.min(54, size));
        int remainder = clamped % 9;
        return remainder == 0 ? clamped : clamped + (9 - remainder);
    }
}