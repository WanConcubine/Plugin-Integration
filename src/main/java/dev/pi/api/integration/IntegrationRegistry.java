package dev.pi.api.integration;

import java.util.Optional;

public interface IntegrationRegistry {

    boolean isLoaded(String modId);

    String version(String modId);

    <T> Optional<T> adapter(Class<T> type);
}