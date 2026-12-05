package dev.pi.api.permission;

import java.util.UUID;

public interface PermissionService {

    boolean isAvailable();

    String providerId();

    boolean has(UUID player, String node);

    String prefix(UUID player);

    String suffix(UUID player);

    int opLevel(UUID player);
}