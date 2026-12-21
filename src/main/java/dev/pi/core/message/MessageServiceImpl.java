package dev.pi.core.message;

import dev.pi.api.message.MessageService;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class MessageServiceImpl implements MessageService {

    private static final System.Logger LOG = System.getLogger("pi.messages");
    private static final List<String> BUNDLED = List.of("zh_cn", "en_us");
    private static final String RESOURCE_PREFIX = "assets/pi/lang/";

    private final Path overrideDirectory;
    private final Yaml yaml = new Yaml(new SafeConstructor(new LoaderOptions()));

    private volatile String language = "zh_cn";
    private volatile Map<String, String> primary = Map.of();
    private volatile Map<String, String> secondary = Map.of();

    public MessageServiceImpl(Path overrideDirectory) {
        this.overrideDirectory = overrideDirectory;
        configure("zh_cn");
    }

    public void configure(String requested) {
        String normalized = requested == null || requested.isBlank()
                ? "zh_cn" : requested.trim().toLowerCase(Locale.ROOT);
        if (!BUNDLED.contains(normalized)) {
            LOG.log(System.Logger.Level.WARNING, "unknown language '" + requested + "'; falling back to en_us");
            normalized = "en_us";
        }
        Map<String, String> base = loadResource(normalized);
        base.putAll(loadOverride(normalized));
        Map<String, String> fallback = "en_us".equals(normalized) ? loadResource("zh_cn") : Map.of();
        this.language = normalized;
        this.primary = Map.copyOf(base);
        this.secondary = Map.copyOf(fallback);
    }

    @Override
    public String get(String key, Object... args) {
        if (key == null) {
            return "";
        }
        String pattern = primary.get(key);
        if (pattern == null) {
            pattern = secondary.get(key);
        }
        if (pattern == null) {
            pattern = key;
        }
        if (args == null || args.length == 0 || !pattern.contains("{}")) {
            return pattern;
        }
        StringBuilder builder = new StringBuilder(pattern.length() + 16);
        int cursor = 0;
        int argIndex = 0;
        while (argIndex < args.length) {
            int placeholder = pattern.indexOf("{}", cursor);
            if (placeholder < 0) {
                break;
            }
            builder.append(pattern, cursor, placeholder);
            builder.append(args[argIndex] == null ? "" : args[argIndex]);
            cursor = placeholder + 2;
            argIndex++;
        }
        builder.append(pattern, cursor, pattern.length());
        return builder.toString();
    }

    @Override
    public boolean has(String key) {
        return key != null && (primary.containsKey(key) || secondary.containsKey(key));
    }

    @Override
    public String language() {
        return language;
    }

    @Override
    public Collection<String> languages() {
        return List.copyOf(BUNDLED);
    }

    @Override
    public void reload() {
        configure(language);
    }

    private Map<String, String> loadResource(String lang) {
        String path = RESOURCE_PREFIX + lang + ".yml";
        ClassLoader loader = MessageServiceImpl.class.getClassLoader();
        try (InputStream stream = loader.getResourceAsStream(path)) {
            if (stream == null) {
                LOG.log(System.Logger.Level.WARNING, "missing bundled language file " + path);
                return new LinkedHashMap<>();
            }
            return parse(new InputStreamReader(stream, StandardCharsets.UTF_8));
        } catch (Exception ex) {
            LOG.log(System.Logger.Level.ERROR, "failed to load bundled language file " + path, ex);
            return new LinkedHashMap<>();
        }
    }

    private Map<String, String> loadOverride(String lang) {
        if (overrideDirectory == null) {
            return Map.of();
        }
        Path file = overrideDirectory.resolve(lang + ".yml");
        if (!Files.isRegularFile(file)) {
            return Map.of();
        }
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            return parse(reader);
        } catch (Exception ex) {
            LOG.log(System.Logger.Level.ERROR, "failed to read language override " + file, ex);
            return Map.of();
        }
    }

    private Map<String, String> parse(Reader reader) {
        Object loaded = yaml.load(reader);
        Map<String, String> result = new LinkedHashMap<>();
        if (loaded instanceof Map<?, ?> map) {
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (entry.getKey() != null && entry.getValue() != null) {
                    result.put(String.valueOf(entry.getKey()), String.valueOf(entry.getValue()));
                }
            }
        }
        return result;
    }
}
