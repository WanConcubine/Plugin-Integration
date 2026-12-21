package dev.pi.module.menus;

import dev.pi.api.message.MessageService;
import dev.pi.api.module.ModuleConfig;

import java.util.List;
import java.util.Locale;
import java.util.Map;

record MenuTriggerSettings(
        boolean enabled,
        String menuId,
        String material,
        String name,
        List<String> lore,
        boolean glow
) {
    private static final boolean DEFAULT_ENABLED = true;
    private static final String DEFAULT_MENU = "main";
    private static final String DEFAULT_MATERIAL = "minecraft:compass";
    private static final boolean DEFAULT_GLOW = true;

    static MenuTriggerSettings defaults(MessageService messages) {
        return new MenuTriggerSettings(DEFAULT_ENABLED, DEFAULT_MENU, DEFAULT_MATERIAL,
                messages.get("defaults.menu_item.name"),
                List.of(messages.get("defaults.menu_item.lore")),
                DEFAULT_GLOW);
    }

    static MenuTriggerSettings from(ModuleConfig config, MessageService messages) {
        if (!(config.raw().get("menu_item") instanceof Map<?, ?>)) {
            return defaults(messages);
        }
        String menuId = config.getString("menu_item.menu", DEFAULT_MENU).trim().toLowerCase(Locale.ROOT);
        return new MenuTriggerSettings(
                config.getBoolean("menu_item.enabled", DEFAULT_ENABLED),
                menuId.isEmpty() ? DEFAULT_MENU : menuId,
                config.getString("menu_item.material", DEFAULT_MATERIAL).trim(),
                config.getString("menu_item.name", messages.get("defaults.menu_item.name")),
                config.getStringList("menu_item.lore"),
                config.getBoolean("menu_item.glow", DEFAULT_GLOW));
    }
}
