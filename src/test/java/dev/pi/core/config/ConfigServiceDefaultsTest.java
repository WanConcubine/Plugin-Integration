package dev.pi.core.config;

import dev.pi.api.PiLogger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfigServiceDefaultsTest {

    @TempDir
    Path tempDir;

    @Test
    void writesChineseDefaultsByDefault() throws Exception {
        ConfigService service = new ConfigService(tempDir, new SilentLogger());
        assertEquals("zh_cn", service.language());
        assertTrue(Files.readString(tempDir.resolve("chat.yml")).contains("加入了服务器"));
        assertTrue(Files.readString(tempDir.resolve("economy.yml")).contains("name: 金币"));
        assertTrue(Files.readString(tempDir.resolve("menus.yml")).contains("服务器菜单"));
    }

    @Test
    void writesEnglishDefaultsWhenConfigured() throws Exception {
        Files.writeString(tempDir.resolve("modules.yml"), "language: en_us\n");
        ConfigService service = new ConfigService(tempDir, new SilentLogger());
        assertEquals("en_us", service.language());
        assertTrue(Files.readString(tempDir.resolve("chat.yml")).contains("joined the server"));
        assertTrue(Files.readString(tempDir.resolve("economy.yml")).contains("name: Coins"));
        assertTrue(Files.readString(tempDir.resolve("menus.yml")).contains("Server Menu"));
        assertTrue(Files.readString(tempDir.resolve("permissions.yml")).contains("display groups"));
        assertTrue(Files.readString(tempDir.resolve("tools.yml")).contains("Welcome to the server"));
    }

    @Test
    void allDefaultTemplatesExistInBothLanguages() {
        ClassLoader loader = ConfigServiceDefaultsTest.class.getClassLoader();
        List<String> files = List.of("audit.yml", "placeholders.yml", "commands.yml", "economy.yml",
                "chat.yml", "permissions.yml", "claims.yml", "worlds.yml", "menus.yml", "tools.yml",
                "menu-main.yml", "shop.yml");
        for (String lang : List.of("zh_cn", "en_us")) {
            for (String file : files) {
                assertTrue(loader.getResource("assets/pi/defaults/" + lang + "/" + file) != null,
                        "missing " + lang + "/" + file);
            }
        }
    }

    private static final class SilentLogger implements PiLogger {
        @Override
        public void info(String message, Object... args) {
        }

        @Override
        public void warn(String message, Object... args) {
        }

        @Override
        public void error(String message, Object... args) {
        }

        @Override
        public void error(String message, Throwable throwable) {
        }
    }
}
