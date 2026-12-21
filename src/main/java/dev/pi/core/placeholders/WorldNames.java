package dev.pi.core.placeholders;

import dev.pi.api.message.MessageService;

import java.util.Locale;
import java.util.Map;

public final class WorldNames {

    private WorldNames() {
    }

    public static String displayName(String dimensionId, Map<String, String> overrides,
                                     MessageService messages) {
        if (dimensionId == null || dimensionId.isBlank()) {
            return "";
        }
        String id = dimensionId.trim().toLowerCase(Locale.ROOT);
        if (overrides != null) {
            String custom = overrides.get(id);
            if (custom != null && !custom.isBlank()) {
                return custom;
            }
        }
        String key = "dimension." + id.replace(':', '.');
        if (messages != null && messages.has(key)) {
            String value = messages.get(key);
            if (value != null && !value.isBlank() && !key.equals(value)) {
                return value;
            }
        }
        int colon = id.indexOf(':');
        String namespace = colon >= 0 ? id.substring(0, colon) : "minecraft";
        String path = colon >= 0 ? id.substring(colon + 1) : id;
        String pretty = path.replace('_', ' ').trim();
        if (pretty.isEmpty()) {
            pretty = id;
        }
        return "minecraft".equals(namespace) ? pretty : namespace + ": " + pretty;
    }
}
