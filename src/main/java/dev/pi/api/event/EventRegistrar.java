package dev.pi.api.event;

public interface EventRegistrar {

    void register(Object owner, Object listener);

    void unregisterAll(Object owner);
}