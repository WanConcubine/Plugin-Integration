package dev.pi.core.message;

import dev.pi.api.message.MessageService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MessageServiceImplTest {

    @TempDir
    Path tempDir;

    @Test
    void loadsBundledChineseByDefault() {
        MessageServiceImpl messages = new MessageServiceImpl(tempDir.resolve("lang"));
        assertEquals("zh_cn", messages.language());
        assertEquals("主世界", messages.get("dimension.minecraft.overworld"));
        assertEquals("PI Suite 模块状态", messages.get("core.status.header"));
        assertEquals("模块 tools 已设为 on", messages.get("core.modules.set", "tools", "on"));
        assertTrue(messages.languages().contains("en_us"));
    }

    @Test
    void switchesToEnglishAndFallsBackToChineseThenKey() {
        MessageServiceImpl messages = new MessageServiceImpl(tempDir.resolve("lang"));
        messages.configure("en_us");
        assertEquals("en_us", messages.language());
        assertEquals("Overworld", messages.get("dimension.minecraft.overworld"));
        assertEquals("Module tools set to on", messages.get("core.modules.set", "tools", "on"));
        assertEquals("missing.key", messages.get("missing.key"));
        assertFalse(messages.has("missing.key"));
    }

    @Test
    void unknownLanguageFallsBackToEnglish() {
        MessageServiceImpl messages = new MessageServiceImpl(tempDir.resolve("lang"));
        messages.configure("fr_fr");
        assertEquals("en_us", messages.language());
        assertEquals("Nether", messages.get("dimension.minecraft.the_nether"));
    }

    @Test
    void externalOverrideAndReload() throws Exception {
        Path langDir = tempDir.resolve("lang");
        Files.createDirectories(langDir);
        Files.writeString(langDir.resolve("zh_cn.yml"), "dimension.minecraft.overworld: \"测试主世界\"\n");
        MessageServiceImpl messages = new MessageServiceImpl(langDir);
        assertEquals("测试主世界", messages.get("dimension.minecraft.overworld"));
        assertEquals("PI Suite 模块状态", messages.get("core.status.header"));

        Files.writeString(langDir.resolve("zh_cn.yml"), "dimension.minecraft.overworld: \"新主世界\"\n");
        messages.reload();
        assertEquals("新主世界", messages.get("dimension.minecraft.overworld"));
    }

    @Test
    void coloredReplacesAmpersand() throws Exception {
        Path langDir = tempDir.resolve("color");
        Files.createDirectories(langDir);
        Files.writeString(langDir.resolve("zh_cn.yml"), "test.color: \"&e测试\"\n");
        MessageServiceImpl messages = new MessageServiceImpl(langDir);
        assertEquals("§e测试", messages.getColored("test.color"));
    }
}
