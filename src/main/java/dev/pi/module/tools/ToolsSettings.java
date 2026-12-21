package dev.pi.module.tools;

import dev.pi.api.message.MessageService;
import dev.pi.api.module.ModuleConfig;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public record ToolsSettings(
        boolean motdEnabled,
        String motdLine1,
        String motdLine2,
        boolean maintenanceEnabled,
        String maintenanceKick,
        boolean invseeEnabled,
        boolean invseeEditable,
        boolean enderchestEnabled,
        boolean enderchestEditable,
        boolean kitsEnabled,
        Map<String, KitDefinition> kits,
        boolean leaderboardsEnabled,
        int leaderboardPageSize
) {

    private static final Pattern DURATION = Pattern.compile("(\\d+)([smhd])");
    public static final ResourceLocation MENU_ITEM_ID = ResourceLocation.fromNamespaceAndPath("pi", "menu_item");

    public static ToolsSettings from(ModuleConfig config, MessageService messages) {
        return new ToolsSettings(
                config.getBoolean("motd.enabled", true),
                config.getString("motd.line1", messages.get("defaults.tools.motd.line1")),
                config.getString("motd.line2", messages.get("defaults.tools.motd.line2")),
                config.getBoolean("maintenance.enabled", false),
                config.getString("maintenance.kick_message", messages.get("defaults.tools.maintenance.kick_message")),
                config.getBoolean("invsee.enabled", true),
                config.getBoolean("invsee.editable", false),
                config.getBoolean("enderchest.enabled", true),
                config.getBoolean("enderchest.editable", false),
                config.getBoolean("kits.enabled", true),
                kits(config),
                config.getBoolean("leaderboards.enabled", true),
                Math.max(5, Math.min(50, config.getInt("leaderboards.page_size", 10)))
        );
    }

    private static Map<String, KitDefinition> kits(ModuleConfig config) {
        Map<String, KitDefinition> kits = new LinkedHashMap<>();
        Object node = node(config.raw(), "kits.definitions");
        if (!(node instanceof Map<?, ?> definitions)) {
            return Map.of();
        }
        for (Map.Entry<?, ?> entry : definitions.entrySet()) {
            if (!(entry.getValue() instanceof Map<?, ?> raw)) {
                continue;
            }
            String name = String.valueOf(entry.getKey()).toLowerCase();
            String permission = raw.get("permission") == null ? "" : String.valueOf(raw.get("permission"));
            int cooldown = seconds(raw.get("cooldown") == null ? null : raw.get("cooldown").toString(), 0);
            boolean autoGive = raw.get("auto_give") != null
                    && Boolean.parseBoolean(raw.get("auto_give").toString());
            List<KitItem> items = new ArrayList<>();
            if (raw.get("items") instanceof List<?> list) {
                for (Object spec : list) {
                    KitItem item = parseItem(spec == null ? "" : spec.toString());
                    if (item != null) {
                        items.add(item);
                    }
                }
            }
            kits.put(name, new KitDefinition(name, permission, cooldown, autoGive, List.copyOf(items)));
        }
        return Map.copyOf(kits);
    }

    private static KitItem parseItem(String spec) {
        String value = spec.trim();
        if (value.isEmpty()) {
            return null;
        }
        String idPart = value;
        int count = 1;
        int lastSpace = value.lastIndexOf(' ');
        if (lastSpace > 0) {
            String tail = value.substring(lastSpace + 1);
            try {
                count = Integer.parseInt(tail);
                idPart = value.substring(0, lastSpace).trim();
            } catch (NumberFormatException ignored) {
                // no explicit count
            }
        }
        ResourceLocation id = ResourceLocation.tryParse(idPart);
        if (id == null) {
            return null;
        }
        return new KitItem(id, Math.max(1, Math.min(64, count)));
    }

    private static Object node(Map<String, Object> raw, String path) {
        Object current = raw;
        for (String segment : path.split("\\.")) {
            if (!(current instanceof Map<?, ?> map)) {
                return null;
            }
            current = map.get(segment);
        }
        return current;
    }

    public static int seconds(String raw, int fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        String value = raw.trim().toLowerCase();
        if (value.equals("perm") || value.equals("permanent")) {
            return 0;
        }
        Matcher matcher = DURATION.matcher(value);
        if (!matcher.matches()) {
            return fallback;
        }
        long amount = Long.parseLong(matcher.group(1));
        long multiplier = switch (matcher.group(2)) {
            case "s" -> 1L;
            case "m" -> 60L;
            case "h" -> 3600L;
            case "d" -> 86_400L;
            default -> 0L;
        };
        return (int) Math.min(86_400L * 365, amount * multiplier);
    }

    public record KitDefinition(String name, String permission, int cooldownSeconds,
                                boolean autoGive, List<KitItem> items) {
    }

    public record KitItem(ResourceLocation id, int count) {
    }
}