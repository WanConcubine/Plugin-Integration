package dev.pi.core.permission;

import dev.pi.testing.TestConfig;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PermissionSettingsTest {

    @Test
    void defaultsMatchOpThenPlayer() {
        PermissionSettings settings = PermissionSettings.defaults();
        PermissionSettings.Group op = settings.match(2, node -> false).orElseThrow();
        assertEquals("op", op.name());
        assertEquals("&c[OP] ", op.prefix());

        PermissionSettings.Group player = settings.match(0, node -> false).orElseThrow();
        assertEquals("player", player.name());
        assertEquals("&a", player.prefix());
    }

    @Test
    void parsesAndSortsGroupsByPriority() {
        TestConfig config = new TestConfig(Map.of(
                "provider", "LuckPerms",
                "fallback_builtin", false,
                "groups", Map.of(
                        "player", Map.of("priority", 0, "op_level", 0, "prefix", "&a"),
                        "vip", Map.of("priority", 50, "permission", "pi.title.vip", "prefix", "&6[VIP] "),
                        "op", Map.of("priority", 100, "op_level", 2, "prefix", "&c[OP] "))));
        PermissionSettings settings = PermissionSettings.from(config);
        assertEquals("luckperms", settings.provider());
        assertFalse(settings.fallbackBuiltin());
        assertEquals(List.of("op", "vip", "player"),
                settings.groups().stream().map(PermissionSettings.Group::name).toList());
    }

    @Test
    void permissionGroupRequiresNode() {
        TestConfig config = new TestConfig(Map.of("groups", Map.of(
                "vip", Map.of("priority", 10, "permission", "pi.title.vip", "suffix", " &7[VIP]"),
                "player", Map.of("priority", 0, "prefix", "&a"))));
        PermissionSettings settings = PermissionSettings.from(config);
        AtomicBoolean holder = new AtomicBoolean(false);
        assertEquals("player", settings.match(0, node -> holder.get()).orElseThrow().name());

        holder.set(true);
        PermissionSettings.Group vip = settings.match(0, node -> holder.get()).orElseThrow();
        assertEquals("vip", vip.name());
        assertEquals(" &7[VIP]", vip.suffix());
    }

    @Test
    void missingGroupsFallsBackToDefaults() {
        PermissionSettings settings = PermissionSettings.from(new TestConfig(Map.of("provider", "vanilla")));
        assertEquals("vanilla", settings.provider());
        assertEquals(2, settings.groups().size());
        assertTrue(settings.groups().stream().anyMatch(group -> group.name().equals("op")));
    }
}
