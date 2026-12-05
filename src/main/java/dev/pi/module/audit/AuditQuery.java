package dev.pi.module.audit;

public record AuditQuery(
        String playerName,
        String action,
        Long since,
        String world,
        Integer centerX,
        Integer centerZ,
        Integer radius,
        int page,
        int pageSize
) {
}