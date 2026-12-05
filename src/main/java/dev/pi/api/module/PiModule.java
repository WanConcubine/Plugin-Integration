package dev.pi.api.module;

import java.util.Set;

public interface PiModule {

    String id();

    default String displayName() {
        return id();
    }

    default Set<String> hardRequires() {
        return Set.of();
    }

    default Set<String> softRequires() {
        return Set.of();
    }

    default int priority() {
        return 0;
    }

    void onRegister(ModuleContext ctx);

    default void onEnable(ModuleContext ctx) {
    }

    default void reloadConfig(ModuleContext ctx) {
    }

    default void onDisable(ModuleContext ctx) {
    }

    default void onServerStarting(ModuleContext ctx) {
    }

    default void onServerStarted(ModuleContext ctx) {
    }

    default void onServerStopping(ModuleContext ctx) {
    }
}