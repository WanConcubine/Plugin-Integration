package dev.pi.module.commands;

import dev.pi.testing.TestConfig;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommandsSettingsTest {

    @Test
    void defaults() {
        CommandsSettings settings = CommandsSettings.from(new TestConfig(Map.of()));
        assertTrue(settings.homesEnabled());
        assertTrue(settings.tpaEnabled());
        assertEquals(3, settings.defaultHomeLimit());
        assertEquals("home", settings.defaultHomeName());
        assertEquals(0, settings.homeWarmup());
        assertEquals(3, settings.warpWarmup());
        assertEquals(10, settings.warpCooldown());
        assertEquals(60, settings.tpaTimeout());
        assertFalse(settings.homesCrossWorld());
        assertTrue(settings.warpsCrossWorld());
        assertEquals(100, settings.rtpMinRange());
        assertEquals(5000, settings.rtpMaxRange());
    }

    @Test
    void parsesOverridesAndClamps() {
        CommandsSettings settings = CommandsSettings.from(new TestConfig(Map.of(
                "homes", Map.of("enabled", false, "default_limit", 999, "warmup", "5m", "cooldown", "1h"),
                "tpa", Map.of("timeout", "2d"),
                "rtp", Map.of("min_range", -5, "max_range", 0, "attempts", 999, "cooldown", "bad"))));
        assertFalse(settings.homesEnabled());
        assertEquals(100, settings.defaultHomeLimit());
        assertEquals(300, settings.homeWarmup());
        assertEquals(3600, settings.homeCooldown());
        assertEquals(86_400, settings.tpaTimeout());
        assertEquals(0, settings.rtpMinRange());
        assertEquals(1, settings.rtpMaxRange());
        assertEquals(200, settings.rtpAttempts());
        assertEquals(60, settings.rtpCooldown());
    }
}
