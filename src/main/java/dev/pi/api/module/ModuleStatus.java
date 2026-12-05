package dev.pi.api.module;

public record ModuleStatus(
        String id,
        ModuleMode mode,
        ModuleState state,
        boolean degraded,
        String reason,
        long lastTransitionAt
) {
}