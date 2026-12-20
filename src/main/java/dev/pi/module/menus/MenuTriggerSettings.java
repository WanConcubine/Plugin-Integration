package dev.pi.module.menus;

import java.util.List;

record MenuTriggerSettings(
        boolean enabled,
        String menuId,
        String material,
        String name,
        List<String> lore,
        boolean glow
) {
    static MenuTriggerSettings defaults() {
        return new MenuTriggerSettings(true, "main", "minecraft:compass", "&a服务器菜单",
                List.of("&7右键打开菜单"), true);
    }
}
