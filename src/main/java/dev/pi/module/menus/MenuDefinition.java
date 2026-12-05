package dev.pi.module.menus;

import java.util.List;

public record MenuDefinition(
        String id,
        String title,
        int size,
        String permission,
        String openSound,
        List<MenuItemDefinition> items
) {
}