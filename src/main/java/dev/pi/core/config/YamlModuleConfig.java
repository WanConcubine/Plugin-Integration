package dev.pi.core.config;

import dev.pi.api.module.ModuleConfig;

import java.util.List;
import java.util.Map;
import java.util.Optional;

final class YamlModuleConfig implements ModuleConfig {

    private final Map<String, Object> root;

    YamlModuleConfig(Map<String, Object> root) {
        this.root = root == null ? Map.of() : root;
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
        Optional<Object> value = lookup(path);
        if (value.isEmpty()) {
            return fallback;
        }
        Object raw = value.get();
        return raw instanceof Boolean b ? b : Boolean.parseBoolean(raw.toString());
    }

    @Override
    public int getInt(String path, int fallback) {
        Optional<Object> value = lookup(path);
        if (value.isEmpty()) {
            return fallback;
        }
        Object raw = value.get();
        if (raw instanceof Number number) {
            return number.intValue();
        }
        try {
            return Integer.parseInt(raw.toString());
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    @Override
    public List<String> getStringList(String path) {
        Optional<Object> value = lookup(path);
        if (value.isEmpty()) {
            return List.of();
        }
        Object raw = value.get();
        if (raw instanceof List<?> list) {
            return list.stream().map(Object::toString).toList();
        }
        return List.of(raw.toString());
    }

    @Override
    public Map<String, Object> raw() {
        return root;
    }
}