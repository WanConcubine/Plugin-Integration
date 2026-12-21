package dev.pi.api.placeholder;

import net.minecraft.core.BlockPos;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

public interface PlaceholderService {

    boolean isAvailable();

    String resolve(String template, PlaceholderContext context);

    void register(String namespace, String key, PlaceholderProvider provider, Object owner);

    void unregisterAll(Object owner);

    void configure(PlaceholderSettings settings);

    Collection<String> keys();

    @FunctionalInterface
    interface PlaceholderProvider {
        String resolve(PlaceholderContext context);
    }

    record PlaceholderContext(UUID player, String world, BlockPos pos) {
    }

    record PlaceholderSettings(int cacheTicks, int maxRecursion, int maxLength, String unknown,
                               Map<String, String> worldNames) {
        public PlaceholderSettings(int cacheTicks, int maxRecursion, int maxLength, String unknown) {
            this(cacheTicks, maxRecursion, maxLength, unknown, Map.of());
        }

        public PlaceholderSettings {
            cacheTicks = Math.max(0, cacheTicks);
            maxRecursion = Math.max(0, Math.min(32, maxRecursion));
            maxLength = Math.max(1, maxLength);
            unknown = unknown == null ? "" : unknown;
            worldNames = worldNames == null ? Map.of() : Map.copyOf(worldNames);
        }
    }
}