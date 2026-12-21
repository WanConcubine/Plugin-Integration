package dev.pi.module.menus;

import dev.pi.core.message.MessageServiceImpl;
import dev.pi.testing.TestConfig;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MenuTriggerSettingsTest {
    private static final MessageServiceImpl MESSAGES = new MessageServiceImpl(Path.of("build/test-lang"));


    @Test
    void missingSectionUsesDefaults() {
        MenuTriggerSettings settings = MenuTriggerSettings.from(new TestConfig(Map.of()), MESSAGES);
        assertTrue(settings.enabled());
        assertEquals("main", settings.menuId());
        assertEquals("minecraft:compass", settings.material());
        assertEquals("&a服务器菜单", settings.name());
        assertEquals(List.of("&7右键打开菜单"), settings.lore());
        assertTrue(settings.glow());
    }

    @Test
    void readsAndNormalizesConfiguredValues() {
        TestConfig config = new TestConfig(Map.of("menu_item", Map.of(
                "enabled", false,
                "menu", " Shop ",
                "material", "minecraft:clock",
                "name", "&b时钟菜单",
                "lore", List.of("&7line1", "&7line2"),
                "glow", false)));
        MenuTriggerSettings settings = MenuTriggerSettings.from(config, MESSAGES);
        assertFalse(settings.enabled());
        assertEquals("shop", settings.menuId());
        assertEquals("minecraft:clock", settings.material());
        assertEquals("&b时钟菜单", settings.name());
        assertEquals(List.of("&7line1", "&7line2"), settings.lore());
        assertFalse(settings.glow());
    }

    @Test
    void blankMenuFallsBackToMain() {
        MenuTriggerSettings settings = MenuTriggerSettings.from(new TestConfig(Map.of("menu_item", Map.of(
                "menu", "   "))), MESSAGES);
        assertEquals("main", settings.menuId());
    }
}
