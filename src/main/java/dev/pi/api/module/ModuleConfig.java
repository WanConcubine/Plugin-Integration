package dev.pi.api.module;

import java.util.List;
import java.util.Map;
import java.util.Optional;

public interface ModuleConfig {

    Optional<String> getString(String path);

    String getString(String path, String fallback);

    boolean getBoolean(String path, boolean fallback);

    int getInt(String path, int fallback);

    List<String> getStringList(String path);

    Map<String, Object> raw();
}