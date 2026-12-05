package dev.pi.module.audit;

public record AuditEntry(AuditRecord record, ContainerSnapshot before, ContainerSnapshot after) {

    public static AuditEntry simple(AuditRecord record) {
        return new AuditEntry(record, null, null);
    }

    public boolean hasSnapshots() {
        return before != null && after != null;
    }
}