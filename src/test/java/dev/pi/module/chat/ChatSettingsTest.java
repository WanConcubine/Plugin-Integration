package dev.pi.module.chat;

import dev.pi.core.message.MessageServiceImpl;
import dev.pi.testing.TestConfig;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatSettingsTest {
    private static final MessageServiceImpl MESSAGES = new MessageServiceImpl(Path.of("build/test-lang"));


    @Test
    void defaultsAndClamps() {
        ChatSettings defaults = ChatSettings.from(new TestConfig(Map.of()), MESSAGES);
        assertTrue(defaults.formatEnabled());
        assertEquals(16, defaults.nicknameMaxLength());
        assertEquals(1800L, defaults.muteDefaultSeconds());
        assertTrue(defaults.privateMessageEnabled());
        assertTrue(defaults.format().contains("%prefix%%nickname%%suffix%"));

        ChatSettings clamped = ChatSettings.from(new TestConfig(Map.of(
                "nickname", Map.of("max_length", 99),
                "mute", Map.of("default_duration", "2h"))), MESSAGES);
        assertEquals(32, clamped.nicknameMaxLength());
        assertEquals(7200L, clamped.muteDefaultSeconds());
    }

    @Test
    void parsesDurations() {
        assertEquals(30, ChatSettings.seconds("30s", 1));
        assertEquals(180, ChatSettings.seconds("3m", 1));
        assertEquals(7200, ChatSettings.seconds("2H", 1));
        assertEquals(86_400, ChatSettings.seconds("1d", 1));
        assertEquals(0, ChatSettings.seconds("perm", 1));
        assertEquals(0, ChatSettings.seconds("permanent", 1));
        assertEquals(5, ChatSettings.seconds("bad", 5));
        assertEquals(5, ChatSettings.seconds(null, 5));
    }

    @Test
    void formatDisabledViaConfig() {
        ChatSettings settings = ChatSettings.from(new TestConfig(Map.of("format_enabled", false)), MESSAGES);
        assertFalse(settings.formatEnabled());
    }
}
