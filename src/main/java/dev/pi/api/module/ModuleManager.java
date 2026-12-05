package dev.pi.api.module;

import java.util.Collection;

public interface ModuleManager {

    Collection<ModuleStatus> statuses();

    ModuleStatus status(String id);

    boolean isActive(String id);

    String reason(String id);

    void setMode(String id, ModuleMode mode);

    void reload();
}