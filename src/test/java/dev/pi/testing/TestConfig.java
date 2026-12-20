package dev.pi.testing;

import dev.pi.api.module.ModuleConfig;

import java.util.List;
import java.util.Map;
import java.util.Optional;

public final class TestConfig implements ModuleConfig {

    private final Map<String, Object> root;

    public TestConfig(Map<String, Object> root) {
        this.root = root;
    }

    private Optional<Object> lookup(String path) {
        Object current = root;
        for (String part : path.split("\\.")) {
            if (!(current instanceof Map<?, ?> map)) {
                return Optional.empty();
            }
            current = map.get(part);
            if (current == null) {
                return Optional.empty();
            }
        }
        return Optional.of(current);
    }

    @Override
    public Optional<String> getString(String path) {
        return lookup(path).map(Object::toString);
    }

    @Override
    public String getString(String path, String fallback) {
        return getString(path).orElse(fallback);
    }

    @Override
    public boolean getBoolean(String path, boolean fallback) {
        return lookup(path).map(value -> value instanceof Boolean b ? b : Boolean.parseBoolean(value.toString()))
                .orElse(fallback);
    }

    @Override
    public int getInt(String path, int fallback) {
        return lookup(path).map(value -> {
            if (value instanceof Number number) {
                return number.intValue();
            }
            try {
                return Integer.parseInt(value.toString());
            } catch (NumberFormatException ex) {
                return fallback;
            }
        }).orElse(fallback);
    }

    @Override
    public List<String> getStringList(String path) {
        return lookup(path).map(value -> {
            if (value instanceof List<?> list) {
                return list.stream().map(Object::toString).toList();
            }
            return List.of(value.toString());
        }).orElse(List.of());
    }

    @Override
    public Map<String, Object> raw() {
        return root;
    }
}
