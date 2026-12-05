package dev.pi.api.event;

import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;

import java.util.UUID;

public class PiMenuOpenEvent extends Event implements ICancellableEvent {

    private final UUID player;
    private final String menuId;
    private final String source;

    public PiMenuOpenEvent(UUID player, String menuId, String source) {
        this.player = player;
        this.menuId = menuId;
        this.source = source;
    }

    public UUID player() {
        return player;
    }

    public String menuId() {
        return menuId;
    }

    public String source() {
        return source;
    }
}