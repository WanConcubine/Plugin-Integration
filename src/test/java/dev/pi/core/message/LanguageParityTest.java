package dev.pi.core.message;

import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.InputStream;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LanguageParityTest {

    @Test
    void zhCnAndEnUsHaveSameKeys() {
        Set<String> zh = keys("zh_cn");
        Set<String> en = keys("en_us");
        Set<String> missingInEn = new TreeSet<>(zh);
        missingInEn.removeAll(en);
        Set<String> missingInZh = new TreeSet<>(en);
        missingInZh.removeAll(zh);
        assertTrue(missingInEn.isEmpty(), "missing in en_us: " + missingInEn);
        assertTrue(missingInZh.isEmpty(), "missing in zh_cn: " + missingInZh);
        assertFalse(zh.isEmpty());
    }

    @Test
    void helpEntriesHaveUsageAndDescription() {
        Set<String> zh = keys("zh_cn");
        for (String key : zh) {
            if (key.startsWith("help.") && key.endsWith(".usage") && !key.equals("help.detail.usage")) {
                String desc = key.substring(0, key.length() - ".usage".length()) + ".desc";
                assertTrue(zh.contains(desc), "missing " + desc);
            }
        }
    }

    private static Set<String> keys(String lang) {
        ClassLoader loader = LanguageParityTest.class.getClassLoader();
        try (InputStream stream = loader.getResourceAsStream("assets/pi/lang/" + lang + ".yml")) {
            Map<?, ?> map = new Yaml(new SafeConstructor(new LoaderOptions())).load(stream);
            Set<String> keys = new TreeSet<>();
            map.keySet().forEach(key -> keys.add(String.valueOf(key)));
            return keys;
        } catch (Exception ex) {
            throw new AssertionError("failed to load " + lang, ex);
        }
    }
}
