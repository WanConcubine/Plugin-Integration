package dev.pi.api.event;

import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;

import java.util.UUID;

public final class PiEconomyPreTransactionEvent extends Event implements ICancellableEvent {

    private final UUID from;
    private final UUID to;
    private final long amount;
    private final String reason;
    private final String reference;
    private final String moduleId;
    private final String providerId;

    public PiEconomyPreTransactionEvent(UUID from,
                                        UUID to,
                                        long amount,
                                        String reason,
                                        String reference,
                                        String moduleId,
                                        String providerId) {
        this.from = from;
        this.to = to;
        this.amount = amount;
        this.reason = reason;
        this.reference = reference;
        this.moduleId = moduleId;
        this.providerId = providerId;
    }

    public UUID from() {
        return from;
    }

    public UUID to() {
        return to;
    }

    public long amount() {
        return amount;
    }

    public String reason() {
        return reason;
    }

    public String reference() {
        return reference;
    }

    public String moduleId() {
        return moduleId;
    }

    public String providerId() {
        return providerId;
    }
}