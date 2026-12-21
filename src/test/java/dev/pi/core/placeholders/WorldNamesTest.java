package dev.pi.core.placeholders;

import dev.pi.api.message.MessageService;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class WorldNamesTest {

    @Test
    void usesConfigOverrideFirst() {
        assertEquals("测试维度", WorldNames.displayName("pi:spike_test",
                Map.of("pi:spike_test", "测试维度"), new FakeMessages()));
    }

    @Test
    void usesMessageKeyForVanillaDimensions() {
        FakeMessages messages = new FakeMessages();
        assertEquals("主世界", WorldNames.displayName("minecraft:overworld", Map.of(), messages));
        assertEquals("下界", WorldNames.displayName("minecraft:the_nether", Map.of(), messages));
        assertEquals("末地", WorldNames.displayName("minecraft:the_end", Map.of(), messages));
    }

    @Test
    void prettifiesUnknownCustomDimensions() {
        assertEquals("pi: spike test", WorldNames.displayName("pi:spike_test", Map.of(), new FakeMessages()));
        assertEquals("custom dim", WorldNames.displayName("minecraft:custom_dim", Map.of(), new FakeMessages()));
    }

    @Test
    void handlesNullAndBlank() {
        assertEquals("", WorldNames.displayName(null, Map.of(), new FakeMessages()));
        assertEquals("", WorldNames.displayName("  ", Map.of(), new FakeMessages()));
    }

    private static final class FakeMessages implements MessageService {
        private static final Map<String, String> VALUES = Map.of(
                "dimension.minecraft.overworld", "主世界",
                "dimension.minecraft.the_nether", "下界",
                "dimension.minecraft.the_end", "末地");

        @Override
        public String get(String key, Object... args) {
            return VALUES.getOrDefault(key, key);
        }

        @Override
        public boolean has(String key) {
            return VALUES.containsKey(key);
        }

        @Override
        public String language() {
            return "zh_cn";
        }

        @Override
        public java.util.Collection<String> languages() {
            return java.util.List.of("zh_cn", "en_us");
        }

        @Override
        public void reload() {
        }
    }
}
