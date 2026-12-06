package dev.pi.api.event;

import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;

import java.util.UUID;

public final class PiWorldRuleChangeEvent extends Event implements ICancellableEvent {

    private final String world;
    private final String rule;
    private final String oldValue;
    private final String newValue;
    private final UUID actor;

    public PiWorldRuleChangeEvent(String world, String rule, String oldValue, String newValue, UUID actor) {
        this.world = world;
        this.rule = rule;
        this.oldValue = oldValue;
        this.newValue = newValue;
        this.actor = actor;
    }

    public String world() {
        return world;
    }

    public String rule() {
        return rule;
    }

    public String oldValue() {
        return oldValue;
    }

    public String newValue() {
        return newValue;
    }

    public UUID actor() {
        return actor;
    }
}