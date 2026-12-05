package dev.pi.api.event;

import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;

import java.util.UUID;

public final class PiChatFormatEvent extends Event implements ICancellableEvent {

    private final UUID player;
    private final String message;
    private String format;
    private String prefix;
    private String suffix;
    private String nickname;

    public PiChatFormatEvent(UUID player, String message, String format,
                             String prefix, String suffix, String nickname) {
        this.player = player;
        this.message = message;
        this.format = format;
        this.prefix = prefix;
        this.suffix = suffix;
        this.nickname = nickname;
    }

    public UUID player() {
        return player;
    }

    public String message() {
        return message;
    }

    public String format() {
        return format;
    }

    public void setFormat(String format) {
        this.format = format;
    }

    public String prefix() {
        return prefix;
    }

    public void setPrefix(String prefix) {
        this.prefix = prefix;
    }

    public String suffix() {
        return suffix;
    }

    public void setSuffix(String suffix) {
        this.suffix = suffix;
    }

    public String nickname() {
        return nickname;
    }

    public void setNickname(String nickname) {
        this.nickname = nickname;
    }
}