package dev.pi.api.module;

import java.util.Locale;

public enum ModuleMode {
    ON,
    AUTO,
    OFF;

    public static ModuleMode parse(String value, ModuleMode fallback) {
        if (value == null) {
            return fallback;
        }
        return switch (value.trim().toLowerCase(Locale.ROOT)) {
            case "on" -> ON;
            case "auto" -> AUTO;
            case "off" -> OFF;
            default -> fallback;
        };
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }
}