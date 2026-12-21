package dev.pi.api.message;

import java.util.Collection;

public interface MessageService {

    String get(String key, Object... args);

    default String getColored(String key, Object... args) {
        return get(key, args).replace('&', '§');
    }

    boolean has(String key);

    String language();

    Collection<String> languages();

    void reload();
}
