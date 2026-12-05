package dev.pi.api.event;

import dev.pi.api.economy.EconomyService;
import net.neoforged.bus.api.Event;

import java.util.UUID;

public final class PiEconomyPostTransactionEvent extends Event {

    private final UUID from;
    private final UUID to;
    private final long amount;
    private final String reason;
    private final String reference;
    private final String moduleId;
    private final String providerId;
    private final EconomyService.Status status;
    private final long fromBalanceAfter;
    private final long toBalanceAfter;

    public PiEconomyPostTransactionEvent(UUID from,
                                         UUID to,
                                         long amount,
                                         String reason,
                                         String reference,
                                         String moduleId,
                                         String providerId,
                                         EconomyService.Status status,
                                         long fromBalanceAfter,
                                         long toBalanceAfter) {
        this.from = from;
        this.to = to;
        this.amount = amount;
        this.reason = reason;
        this.reference = reference;
        this.moduleId = moduleId;
        this.providerId = providerId;
        this.status = status;
        this.fromBalanceAfter = fromBalanceAfter;
        this.toBalanceAfter = toBalanceAfter;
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

    public EconomyService.Status status() {
        return status;
    }

    public long fromBalanceAfter() {
        return fromBalanceAfter;
    }

    public long toBalanceAfter() {
        return toBalanceAfter;
    }
}