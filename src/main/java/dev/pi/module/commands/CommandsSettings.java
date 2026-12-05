package dev.pi.module.commands;

import dev.pi.api.module.ModuleConfig;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public record CommandsSettings(
        boolean homesEnabled,
        boolean warpsEnabled,
        boolean spawnEnabled,
        boolean tpaEnabled,
        boolean backEnabled,
        boolean rtpEnabled,
        boolean topEnabled,
        boolean jumpEnabled,
        boolean utilityTrash,
        boolean utilityHat,
        boolean utilityMore,
        boolean utilityRepair,
        boolean utilityWorkbench,
        boolean flyEnabled,
        boolean godEnabled,
        boolean healEnabled,
        boolean feedEnabled,
        boolean speedEnabled,
        int defaultHomeLimit,
        String defaultHomeName,
        int homeWarmup,
        int homeCooldown,
        int warpWarmup,
        int warpCooldown,
        int spawnWarmup,
        int spawnCooldown,
        int tpaWarmup,
        int tpaCooldown,
        int tpaTimeout,
        boolean homesCrossWorld,
        boolean warpsCrossWorld,
        boolean tpaCrossWorld,
        boolean backOnDeath,
        boolean backOnTeleport,
        int rtpMinRange,
        int rtpMaxRange,
        int rtpAttempts,
        int rtpCooldown
) {

    private static final Pattern DURATION = Pattern.compile("(\\d+)([smhd])");

    public static CommandsSettings from(ModuleConfig config) {
        return new CommandsSettings(
                config.getBoolean("homes.enabled", true),
                config.getBoolean("warps.enabled", true),
                config.getBoolean("spawn.enabled", true),
                config.getBoolean("tpa.enabled", true),
                config.getBoolean("back.enabled", true),
                config.getBoolean("rtp.enabled", true),
                config.getBoolean("top.enabled", true),
                config.getBoolean("jump.enabled", true),
                config.getBoolean("utilities.trash", true),
                config.getBoolean("utilities.hat", true),
                config.getBoolean("utilities.more", true),
                config.getBoolean("utilities.repair", true),
                config.getBoolean("utilities.workbench", true),
                config.getBoolean("moderation.fly", true),
                config.getBoolean("moderation.god", true),
                config.getBoolean("moderation.heal", true),
                config.getBoolean("moderation.feed", true),
                config.getBoolean("moderation.speed", true),
                clamp(config.getInt("homes.default_limit", 3), 1, 100),
                config.getString("homes.default_name", "home"),
                seconds(config.getString("homes.warmup", "0s"), 0),
                seconds(config.getString("homes.cooldown", "0s"), 0),
                seconds(config.getString("warps.warmup", "3s"), 3),
                seconds(config.getString("warps.cooldown", "10s"), 10),
                seconds(config.getString("spawn.warmup", "3s"), 3),
                seconds(config.getString("spawn.cooldown", "10s"), 10),
                seconds(config.getString("tpa.warmup", "3s"), 3),
                seconds(config.getString("tpa.cooldown", "10s"), 10),
                seconds(config.getString("tpa.timeout", "60s"), 60),
                config.getBoolean("homes.cross_world", false),
                config.getBoolean("warps.cross_world", true),
                config.getBoolean("tpa.cross_world", true),
                config.getBoolean("back.on_death", true),
                config.getBoolean("back.on_teleport", true),
                clamp(config.getInt("rtp.min_range", 100), 0, 100_000),
                clamp(config.getInt("rtp.max_range", 5000), 1, 100_000),
                clamp(config.getInt("rtp.attempts", 20), 1, 200),
                seconds(config.getString("rtp.cooldown", "60s"), 60)
        );
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static int seconds(String raw, int fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        Matcher matcher = DURATION.matcher(raw.trim().toLowerCase());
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
        return (int) Math.min(86_400L, amount * multiplier);
    }
}