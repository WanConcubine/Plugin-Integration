package dev.pi.module.claims;

import dev.pi.testing.TestConfig;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClaimsSettingsTest {

    @Test
    void defaults() {
        ClaimsSettings settings = ClaimsSettings.from(new TestConfig(Map.of()));
        assertEquals("auto", settings.provider());
        assertEquals(9, settings.maxClaims());
        assertEquals(0L, settings.claimCost());
        assertEquals("allow", settings.defaultFlags().get("build"));
        assertEquals("deny", settings.defaultFlags().get("pvp"));
        assertEquals("deny", settings.defaultFlags().get("explosion"));
    }

    @Test
    void clampsAndFiltersInvalidFlags() {
        ClaimsSettings settings = ClaimsSettings.from(new TestConfig(Map.of(
                "max_claims", 5000,
                "claim_cost", "150",
                "flags", Map.of(
                        "build", "DENY",
                        "pvp", "maybe",
                        "unknown", "deny"))));
        assertEquals(1000, settings.maxClaims());
        assertEquals(150L, settings.claimCost());
        assertEquals("deny", settings.defaultFlags().get("build"));
        assertEquals("deny", settings.defaultFlags().get("pvp"));
        assertFalse(settings.defaultFlags().containsKey("unknown"));
        for (String flag : ClaimsSettings.FLAGS) {
            assertTrue(settings.defaultFlags().containsKey(flag));
        }
    }
}
