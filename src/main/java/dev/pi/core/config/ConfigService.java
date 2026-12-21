package dev.pi.core.config;

import dev.pi.api.PiLogger;
import dev.pi.api.module.ModuleConfig;
import dev.pi.api.module.ModuleMode;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ConfigService {

    private static final List<String> MODULE_IDS = List.of(
            "audit", "placeholders", "menus", "chat", "economy", "claims", "tools", "worlds", "auth"
    );

    private final Path directory;
    private final Path modulesFile;
    private final Path permissionsFile;
    private final PiLogger logger;
    private final Yaml yaml = new Yaml(new SafeConstructor(new LoaderOptions()));
    private final Map<String, ModuleMode> modes = new LinkedHashMap<>();
    private final Map<String, ModuleConfig> moduleConfigs = new HashMap<>();

    private boolean debug;
    private String language = "zh_cn";

    public ConfigService(Path directory, PiLogger logger) {
        this.directory = directory;
        this.modulesFile = directory.resolve("modules.yml");
        this.permissionsFile = directory.resolve("permissions.yml");
        this.logger = logger;
        try {
            Files.createDirectories(directory);
        } catch (IOException ex) {
            logger.error("failed to create config directory {}", directory, ex);
        }
        loadOrCreate();
        ensureModuleDefaults();
    }

    public Collection<String> knownModules() {
        return MODULE_IDS;
    }

    public ModuleMode mode(String id, ModuleMode fallback) {
        return modes.getOrDefault(id, fallback);
    }

    public void setMode(String id, ModuleMode mode) {
        if (!MODULE_IDS.contains(id)) {
            return;
        }
        modes.put(id, mode);
        writeModules();
    }

    public ModuleConfig moduleConfig(String id) {
        return moduleConfigs.computeIfAbsent(id, key -> {
            Path file = directory.resolve(key + ".yml");
            Map<String, Object> root = loadMap(file);
            return new YamlModuleConfig(root);
        });
    }

    public ModuleConfig permissionsConfig() {
        return new YamlModuleConfig(loadMap(permissionsFile));
    }

    public boolean debug() {
        return debug;
    }

    public String language() {
        return language;
    }

    public void reload() {
        moduleConfigs.clear();
        loadOrCreate();
    }

    private void loadOrCreate() {
        Map<String, Object> root = loadMap(modulesFile);
        Object modulesNode = root.get("modules");
        modes.clear();
        for (String id : MODULE_IDS) {
            ModuleMode mode = ModuleMode.AUTO;
            if (modulesNode instanceof Map<?, ?> modules) {
                Object raw = modules.get(id);
                if (raw != null) {
                    mode = ModuleMode.parse(raw.toString(), ModuleMode.AUTO);
                }
            }
            modes.put(id, mode);
        }
        Object debugNode = root.get("debug");
        debug = debugNode instanceof Boolean b ? b : Boolean.parseBoolean(String.valueOf(debugNode));
        Object languageNode = root.get("language");
        if (languageNode != null) {
            language = languageNode.toString();
        }
        if (!Files.exists(modulesFile)) {
            writeModules();
        }
    }

    private Map<String, Object> loadMap(Path file) {
        if (!Files.exists(file)) {
            return Map.of();
        }
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            Object loaded = yaml.load(reader);
            if (loaded instanceof Map<?, ?> map) {
                Map<String, Object> result = new LinkedHashMap<>();
                map.forEach((key, value) -> result.put(String.valueOf(key), value));
                return result;
            }
            return Map.of();
        } catch (Exception ex) {
            logger.error("failed to read config {}", file, ex);
            return Map.of();
        }
    }

    private void writeModules() {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("version", 1);

        Map<String, Object> modules = new LinkedHashMap<>();
        for (String id : MODULE_IDS) {
            modules.put(id, modes.getOrDefault(id, ModuleMode.AUTO).id());
        }
        root.put("modules", modules);

        Map<String, Object> commands = new LinkedHashMap<>();
        commands.put("aliases", true);
        commands.put("allow_conflicts", false);
        root.put("commands", commands);

        root.put("language", language);
        root.put("debug", debug);

        try (Writer writer = Files.newBufferedWriter(modulesFile, StandardCharsets.UTF_8)) {
            yaml.dump(root, writer);
        } catch (IOException ex) {
            logger.error("failed to write config {}", modulesFile, ex);
        }
    }

    private void ensureModuleDefaults() {
        writeIfMissing("audit.yml", """
                # PI Suite audit
                log:
                  blocks: true
                  containers: true
                  commands: true
                  sessions: false
                  economy: true
                lookup:
                  page_size: 10
                rollback:
                  batch_limit: 100
                retention_days: 30
                """);
        writeIfMissing("placeholders.yml", """
                cache_ticks: 1
                max_recursion: 8
                max_length: 256
                unknown: ""
                debug: false
                world_names: {}
                # 维度显示名覆盖示例（%pi_player_world_name%）：
                # world_names:
                #   "minecraft:overworld": "主世界"
                #   "pi:spike_test": "测试维度"
                """);
        writeIfMissing("commands.yml", """
                homes:
                  enabled: true
                  default_limit: 3
                  default_name: home
                  warmup: 0s
                  cooldown: 0s
                  cross_world: false
                warps:
                  enabled: true
                  warmup: 3s
                  cooldown: 10s
                  cross_world: true
                spawn:
                  enabled: true
                  warmup: 3s
                  cooldown: 10s
                tpa:
                  enabled: true
                  timeout: 60s
                  warmup: 3s
                  cooldown: 10s
                  cross_world: true
                back:
                  enabled: true
                  on_death: true
                  on_teleport: true
                rtp:
                  enabled: true
                  min_range: 100
                  max_range: 5000
                  attempts: 20
                  cooldown: 60s
                top:
                  enabled: true
                jump:
                  enabled: true
                utilities:
                  trash: true
                  hat: true
                  more: true
                  repair: true
                  workbench: true
                moderation:
                  fly: true
                  god: true
                  heal: true
                  feed: true
                  speed: true
                aliases:
                  mode: auto
                help:
                  override_vanilla: true
                  page_size: 8
                """);
        writeIfMissing("economy.yml", """
                # PI Suite economy（金额均为最小单位；decimals 只影响展示与输入换算）
                provider: auto
                mirror_transactions: true
                currency:
                  id: virtual
                  name: 金币
                  symbol: "G"
                  decimals: 2
                starting_balance: 100
                max_balance: 9223372036854775807
                allow_negative: false
                pay:
                  min: 1
                  max: 1000000
                """);
        writeIfMissing("chat.yml", """
                # PI Suite chat
                format_enabled: true
                format: "&7[%pi_player_world_name%] %prefix%%nickname%%suffix%&7: &f%message%"
                nickname:
                  enabled: true
                  max_length: 16
                mute:
                  default_duration: 30m
                private_message:
                  enabled: true
                join_message: "&e%player% 加入了服务器"
                quit_message: "&e%player% 离开了服务器"
                """);
        writeIfMissing("permissions.yml", """
                # PI Suite 权限与显示组（前缀 / 后缀 / 称号）
                provider: auto        # auto | luckperms | vanilla
                fallback_builtin: true # LuckPerms 前缀/后缀为空时回退内置显示组
                # 按 priority 从高到低取第一个满足的组；op_level 表示所需 OP 等级
                # prefix 末尾的颜色码会延续到玩家名，例如 &c[OP]  让名字变红
                groups:
                  op:
                    priority: 100
                    op_level: 2
                    permission: ""
                    prefix: "&c[OP] "
                    suffix: ""
                  player:
                    priority: 0
                    op_level: 0
                    permission: ""
                    prefix: "&a"
                    suffix: ""
                # 称号示例：
                #  vip:
                #    priority: 50
                #    op_level: 0
                #    permission: pi.title.vip
                #    prefix: "&6[VIP] "
                #    suffix: " &7[尊贵]"
                """);
        writeIfMissing("claims.yml", """
                # PI Suite claims（claim_cost 为最小单位；decimals=2 时 100 = 1.00）
                provider: auto
                max_claims: 9
                claim_cost: 0
                flags:
                  build: allow
                  break: allow
                  interact: allow
                  pvp: deny
                  explosion: deny
                  mob_griefing: deny
                  entry: allow
                  item_pickup: allow
                """);
        writeIfMissing("worlds.yml", """
                # PI Suite worlds：仅每世界 GameRules 覆盖；多世界生命周期另行设计
                # 例：
                # rules:
                #   minecraft:the_nether:
                #     keepInventory: "false"
                rules: {}
                """);
        writeIfMissing("menus.yml", """
                click_cooldown_ms: 250
                default_size: 27
                menu_item:
                  enabled: true
                  menu: main
                  material: minecraft:compass
                  name: "&a服务器菜单"
                  lore:
                    - "&7右键打开菜单"
                  glow: true
                """);
        writeIfMissing("tools.yml", """
                # PI Suite tools
                motd:
                  enabled: true
                  line1: "&a欢迎来到服务器"
                  line2: "&7请遵守规则"
                maintenance:
                  enabled: false
                  kick_message: "&c服务器维护中"
                invsee:
                  enabled: true
                  editable: false
                enderchest:
                  enabled: true
                  editable: false
                kits:
                  enabled: true
                  definitions:
                    starter:
                      permission: ""
                      auto_give: true
                      cooldown: 24h
                      items:
                        - "pi:menu_item 1"
                        - "minecraft:stone_sword 1"
                        - "minecraft:bread 16"
                leaderboards:
                  enabled: true
                  page_size: 10
                """);
    }

    private void writeIfMissing(String name, String content) {
        Path file = directory.resolve(name);
        if (Files.exists(file)) {
            return;
        }
        try {
            Files.writeString(file, content, StandardCharsets.UTF_8);
        } catch (IOException ex) {
            logger.error("failed to write default {}", file, ex);
        }
    }
}