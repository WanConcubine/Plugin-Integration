package dev.pi.core.permission;

import dev.pi.api.module.ModuleConfig;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

public record PermissionSettings(
        String provider,
        boolean fallbackBuiltin,
        List<Group> groups
) {

    public static PermissionSettings defaults() {
        return new PermissionSettings("auto", true, List.of(
                new Group("op", 100, 2, "", "&c[OP] ", ""),
                new Group("player", 0, 0, "", "&a", "")));
    }

    public static PermissionSettings from(ModuleConfig config) {
        String provider = config.getString("provider", "auto").trim().toLowerCase();
        if (provider.isEmpty()) {
            provider = "auto";
        }
        boolean fallback = config.getBoolean("fallback_builtin", true);
        Object groupsNode = config.raw().get("groups");
        if (!(groupsNode instanceof Map<?, ?> rawGroups)) {
            return new PermissionSettings(provider, fallback, defaults().groups());
        }
        List<Group> parsed = new ArrayList<>();
        for (Map.Entry<?, ?> entry : rawGroups.entrySet()) {
            if (!(entry.getValue() instanceof Map<?, ?> raw)) {
                continue;
            }
            String name = String.valueOf(entry.getKey()).toLowerCase();
            int priority = intValue(raw.get("priority"), 0);
            int opLevel = Math.max(0, Math.min(4, intValue(raw.get("op_level"), 0)));
            String permission = stringValue(raw.get("permission"), "");
            String prefix = stringValue(raw.get("prefix"), "");
            String suffix = stringValue(raw.get("suffix"), "");
            parsed.add(new Group(name, priority, opLevel, permission, prefix, suffix));
        }
        return new PermissionSettings(provider, fallback, sort(parsed));
    }

    public Optional<Group> match(int opLevel, Predicate<String> permissionCheck) {
        for (Group group : sort(groups)) {
            if (opLevel < group.opLevel()) {
                continue;
            }
            if (group.permission() != null && !group.permission().isBlank()
                    && (permissionCheck == null || !permissionCheck.test(group.permission()))) {
                continue;
            }
            return Optional.of(group);
        }
        return Optional.empty();
    }

    private static List<Group> sort(List<Group> groups) {
        return groups.stream()
                .sorted(Comparator.comparingInt(Group::priority).reversed())
                .toList();
    }

    private static int intValue(Object value, int fallback) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        if (value == null) {
            return fallback;
        }
        try {
            return Integer.parseInt(value.toString().trim());
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private static String stringValue(Object value, String fallback) {
        return value == null ? fallback : value.toString();
    }

    public record Group(String name, int priority, int opLevel, String permission, String prefix, String suffix) {
    }
}
