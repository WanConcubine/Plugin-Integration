package dev.pi.module.menus;

import java.util.List;

public record MenuItemDefinition(
        int slot,
        String material,
        String name,
        List<String> lore,
        int amount,
        List<MenuAction> actions,
        List<MenuCondition> conditions
) {
    public record MenuAction(
            String type,
            String command,
            String menu,
            String message,
            String sound,
            float volume,
            float pitch
    ) {
    }

    public record MenuCondition(
            String type,
            String node,
            String placeholder,
            String operator,
            String value
    ) {
    }
}