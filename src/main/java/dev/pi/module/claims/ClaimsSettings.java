package dev.pi.module.claims;

import dev.pi.api.module.ModuleConfig;

import java.util.LinkedHashMap;
import java.util.Map;

public record ClaimsSettings(
        String provider,
        int maxClaims,
        long claimCost,
        Map<String, String> defaultFlags
) {

    public static final String[] FLAGS = {
            "build", "break", "interact", "pvp", "explosion",
            "mob_griefing", "entry", "item_pickup"
    };

    private static final Map<String, String> DEFAULT_FLAGS = Map.of(
            "build", "allow",
            "break", "allow",
            "interact", "allow",
            "pvp", "deny",
            "explosion", "deny",
            "mob_griefing", "deny",
            "entry", "allow",
            "item_pickup", "allow"
    );

    public static ClaimsSettings from(ModuleConfig config) {
        return new ClaimsSettings(
                config.getString("provider", "auto").toLowerCase(),
                Math.max(1, Math.min(1000, config.getInt("max_claims", 9))),
                longValue(config, "claim_cost", 0L),
                flags(config)
        );
    }

    private static Map<String, String> flags(ModuleConfig config) {
        Map<String, String> result = new LinkedHashMap<>(DEFAULT_FLAGS);
        if (config.raw().get("flags") instanceof Map<?, ?> raw) {
            for (String flag : FLAGS) {
                Object value = raw.get(flag);
                if (value == null) {
                    continue;
                }
                String text = value.toString().toLowerCase();
                if (text.equals("allow") || text.equals("deny")) {
                    result.put(flag, text);
                }
            }
        }
        return Map.copyOf(result);
    }

    private static long longValue(ModuleConfig config, String path, long fallback) {
        Object node = config.raw();
        for (String segment : path.split("\\.")) {
            if (!(node instanceof Map<?, ?> map)) {
                return fallback;
            }
            node = map.get(segment);
        }
        if (node instanceof Number number) {
            return number.longValue();
        }
        if (node == null) {
            return fallback;
        }
        try {
            return Long.parseLong(node.toString().trim());
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }
}