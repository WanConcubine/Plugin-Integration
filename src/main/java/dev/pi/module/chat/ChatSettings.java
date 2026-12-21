package dev.pi.module.chat;

import dev.pi.api.message.MessageService;
import dev.pi.api.module.ModuleConfig;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public record ChatSettings(
        boolean formatEnabled,
        String format,
        boolean nicknameEnabled,
        int nicknameMaxLength,
        long muteDefaultSeconds,
        boolean privateMessageEnabled,
        String joinMessage,
        String quitMessage
) {

    private static final Pattern DURATION = Pattern.compile("(\\d+)([smhd])");

    public static ChatSettings from(ModuleConfig config, MessageService messages) {
        return new ChatSettings(
                config.getBoolean("format_enabled", true),
                config.getString("format", messages.get("defaults.chat.format")),
                config.getBoolean("nickname.enabled", true),
                clamp(config.getInt("nickname.max_length", 16), 1, 32),
                seconds(config.getString("mute.default_duration", "30m"), 1800),
                config.getBoolean("private_message.enabled", true),
                config.getString("join_message", messages.get("defaults.chat.join_message")),
                config.getString("quit_message", messages.get("defaults.chat.quit_message"))
        );
    }

    public static int seconds(String raw, int fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        String value = raw.trim().toLowerCase();
        if (value.equals("perm") || value.equals("permanent")) {
            return 0;
        }
        Matcher matcher = DURATION.matcher(value);
        if (!matcher.matches()) {
            return fallback;
        }
        long amount = Long.parseLong(matcher.group(1));
        long multiplier = switch (matcher.group(2)) {
            case "s" -> 1L;
            case "m" -> 60L;
            case "h" -> 3600L;
            case "d" -> 86_400L;
            default -> 0L;
        };
        return (int) Math.min(86_400L * 365, amount * multiplier);
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}