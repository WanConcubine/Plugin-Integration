package dev.pi.module.economy;

import dev.pi.core.message.MessageServiceImpl;
import dev.pi.testing.TestConfig;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class EconomySettingsTest {
    private static final MessageServiceImpl MESSAGES = new MessageServiceImpl(Path.of("build/test-lang"));


    @Test
    void defaults() {
        EconomySettings settings = EconomySettings.from(new TestConfig(Map.of()), MESSAGES);
        assertEquals("auto", settings.provider());
        assertEquals(2, settings.decimals());
        assertEquals(100L, settings.startingBalance());
        assertEquals("1.00 G", settings.format(100L));
        assertEquals(100L, settings.parseAmount("1"));
        assertEquals(150L, settings.parseAmount("1.5"));
    }

    @Test
    void clampsAndParsesRawNumbers() {
        EconomySettings settings = EconomySettings.from(new TestConfig(Map.of(
                "currency", Map.of("decimals", 9, "symbol", "$"),
                "starting_balance", "250",
                "pay", Map.of("min", 0, "max", 500))), MESSAGES);
        assertEquals(6, settings.decimals());
        assertEquals(250L, settings.startingBalance());
        assertEquals(1L, settings.payMin());
        assertEquals(500L, settings.payMax());
        assertEquals("2.500000 $", settings.format(2_500_000L));
    }

    @Test
    void rejectsInvalidAmounts() {
        EconomySettings settings = EconomySettings.from(new TestConfig(Map.of()), MESSAGES);
        assertThrows(IllegalArgumentException.class, () -> settings.parseAmount(""));
        assertThrows(IllegalArgumentException.class, () -> settings.parseAmount("-1"));
        assertThrows(IllegalArgumentException.class, () -> settings.parseAmount("0"));
        assertThrows(IllegalArgumentException.class, () -> settings.parseAmount("1.234"));
        assertThrows(IllegalArgumentException.class, () -> settings.parseAmount("abc"));
    }
}
