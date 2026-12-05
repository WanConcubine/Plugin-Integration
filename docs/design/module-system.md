# 模块系统设计（Module System Design）

- 状态：v0.2 草案
- 日期：2026-12-04
- 适用范围：Plugin-Integration，NeoForge 1.21.1，服务端为主
- 关联文档：[常用服务端插件调研](../research/common-server-plugins-survey.md)、[契约索引](../contracts/README.md)

## 1. 目标与原则

做「一个 jar、默认全开、可模块开关」的服务端管理套件。

设计原则：

1. 单 jar 交付，内部模块化。
2. 注册常驻，行为可关。
3. 默认 `auto`（全部启用）；环境不适用时降级或待机；可显式 `on` / `off`。
4. 失败隔离：单个模块异常不拖垮服务器。
5. 禁用不删数据；重新启用后数据仍在。
6. 模块之间只通过 core API 与事件通信，不互相 import。
7. 外部生态只做可选适配（LuckPerms / OPAC / Lightman's Currency / Impactor / TAB）；FTB 全系 ARR，只做运行时软兼容，不做硬依赖。

v1 非目标：

- 不做 Bukkit 插件加载器（不支持直接跑 `.jar` 插件）。
- 不做客户端功能（除必要的占位符/配置同步外）。
- 不做 RPG / 任务 / 自定义怪物等玩法扩展（后续版本）。
- 不做第三方模块加载（v1 不承诺；SPI 保留扩展可能）。

## 2. 术语

| 术语 | 含义 |
|---|---|
| 模块（module） | 内部功能单元，对应一个插件能力域（如 audit） |
| core | 共享服务与 SPI，不含业务功能 |
| bundle | 包含全部模块的单 jar 发行物 |
| 降级（degraded） | 模块仍 ACTIVE，但部分子功能关闭（如 TAB 接管聊天格式） |
| 待机（standby） | 模块已加载、命令已注册，但不执行业务（v1 仅 auth） |
| 注册常驻 | 命令与注册表内容在启动时注册，不随模块开关反复注销 |

## 3. 总体架构

```
bundle.jar
├── core
│   ├── module spi / registry
│   ├── config / storage / scheduler
│   ├── permissions / economy / placeholders 服务接口
│   ├── command / event / ui toolkit
│   └── integration adapters
├── modules
│   ├── audit
│   ├── placeholders
│   ├── menus
│   ├── chat
│   ├── economy
│   ├── claims
│   ├── tools
│   └── auth
└── entrypoint  @Mod("pi")
```

Gradle 多模块：

```
:core
:modules:audit
:modules:placeholders
:modules:menus
:modules:chat
:modules:economy
:modules:claims
:modules:tools
:modules:auth
:modules:rpg          # 后续
:bundle               # 依赖全部模块，产出单 jar
```

规则：

- `core` 不依赖任何模块。
- 模块只依赖 `core`（以及各自的可选适配库）。
- `bundle` 只做聚合，不含业务代码。
- 后续拆分：同一套源码直接产出单模块 jar，`core` 作为共享依赖。

## 4. 模块 SPI

```java
package dev.pi.api.module;

public interface PiModule {
    String id();

    default String displayName() { return id(); }

    default Set<String> hardRequires() { return Set.of(); }

    default Set<String> softRequires() { return Set.of(); }

    default int priority() { return 0; }

    /** 一次性注册：所有模块都会调用（含 disabled），用于命令与配置。 */
    void onRegister(ModuleContext ctx);

    /** 激活：仅 ACTIVE 模块调用，用于监听器、任务与写入器。 */
    default void onEnable(ModuleContext ctx) {}

    /** 停用：幂等；不得删除数据。 */
    default void onDisable(ModuleContext ctx) {}

    default void onServerStarting(ModuleContext ctx) {}

    default void onServerStarted(ModuleContext ctx) {}

    default void onServerStopping(ModuleContext ctx) {}
}
```

`ModuleContext` 暴露 core 服务，模块不得直接引用其他模块的类：

```java
public interface ModuleContext {
    PiModule module();
    ModuleConfig config();
    PiLogger logger();

    PermissionService permissions();
    EconomyService economy();          // 始终非空；isAvailable() 判断
    PlaceholderService placeholders();
    ClaimProvider claims();            // 始终非空；isAvailable() 判断
    Storage storage();
    Scheduler scheduler();

    CommandRegistrar commands();
    EventRegistrar events();
    IntegrationRegistry integrations();

    ModuleStatus status();
}
```

约束：

- `id` 小写、无空格、稳定不变；一旦发布不再改名（配置与数据都依赖它）。
- `hardRequires`：依赖模块必须处于 `ACTIVE`；依赖处于 `STANDBY` / `DISABLED` / `FAILED` 时，本模块也进入 `DISABLED` / `STANDBY` 并记录原因。
- `softRequires`：依赖不可用时降级运行，不阻塞本模块。
- `onRegister` 只做注册与初始化，不得假设服务器已启动、世界已加载。
- `onEnable` 可重复调用（disable 后再 enable）；监听器与任务在这里创建。
- `onDisable` 必须幂等，可被重复调用；不得删除数据。
- 模块的类放在独立包内，禁止跨模块 import。
- 完整契约见 [contracts/module-spi.md](../contracts/module-spi.md)。

## 5. 模块生命周期

状态：

| 状态 | 含义 |
|---|---|
| `DISCOVERED` | 已发现，尚未解析配置 |
| `RESOLVED` | 配置与依赖已解析 |
| `REGISTERED` | 命令 / 静态注册已完成 |
| `ACTIVE` | 正常执行业务（可能带降级子功能） |
| `STANDBY` | 已加载，但不执行业务 |
| `DISABLED` | 配置关闭或依赖不可用 |
| `FAILED` | 初始化异常，已隔离 |
| `STOPPED` | 已停止 |

启动顺序：

1. 构造模块实例（bundle 内静态注册）。
2. 读取 `config/pi/modules.yml` 与各模块配置。
3. 解析 `on` / `auto` / `off`，做硬依赖闭包与循环检测，按拓扑排序。
4. 注册表内容（方块 / 物品 / 数据组件）**无条件注册**，保证存档 ID 稳定。
5. `RegisterCommandsEvent` 中**无条件注册全部模块命令**，执行时再按状态拦截。
6. 对所有模块调用 `onRegister`（注册命令、加载配置）；对 `ACTIVE` 模块按拓扑顺序调用 `onEnable`。
7. 执行环境检测，确定 `ACTIVE`（含降级标记）/ `STANDBY`（降级与待机不阻止命令注册）。
8. 服务器启动完成后，对 `ACTIVE` 模块调用 `onServerStarted`。
9. 关服时逆序调用 `onServerStopping` / `onDisable`。

## 6. 注册与开关语义

### 6.1 注册常驻、行为可关

这是整套机制的核心原则。NeoForge 的注册表和 Brigadier 命令不适合运行期反复注册 / 注销，因此：

- **注册表内容常驻**：即使模块禁用，其方块 / 物品也保持注册，避免存档里的 ID 失效。禁用只关闭行为。
- **命令常驻**：所有模块命令在启动时统一注册。禁用 / 待机的模块，命令仍然存在，但执行时返回明确状态。
- **监听器按模块管理**：禁用时注销该模块的监听器，启用时重新注册。`EventRegistrar` 内部持有每个模块的 listener 引用。
- **调度任务按模块管理**：禁用时取消，启用时重建。
- **数据写入器按模块管理**：禁用后停止写入，但不删除数据。

命令执行守卫示例：

```java
if (!manager.isActive("audit")) {
    ctx.getSource().sendFailure(Component.literal(
        "audit 模块当前不可用：" + manager.reason("audit")));
    return 0;
}
```

### 6.2 运行期开关

`/pi modules set <id> on|auto|off` 会写回 `modules.yml`，并按能力立即应用：

| 变更 | 生效方式 |
|---|---|
| 纯行为模块的 on / off | 立即：注册 / 注销监听器、启停任务 |
| 子功能降级重新判定 | 立即：如 TAB 接管聊天格式 |
| 待机状态重新评估 | 立即：重新执行环境检测 |
| 依赖变化导致的级联禁用 | 立即：按拓扑顺序处理 |
| 命令本身 | 始终已注册；立即按状态拦截 |
| 注册表内容（方块 / 物品） | 常驻；禁用只影响行为 |
| 数据库结构 / 新表迁移 | 需要重启，或在命令中显式执行迁移 |
| 新增内容类型（新方块 / 新物品） | 需要重启（版本升级） |

### 6.3 重启要求

以下操作只写配置并提示「需要重启」，不强行热应用：

- 数据库 schema 变更、跨版本迁移。
- 新增注册表内容。
- 修改 core API 版本或模块硬依赖。

## 7. 配置系统

### 7.1 主配置：`config/pi/modules.yml`

```yaml
version: 1

# mode:
#   "on"   强制启用（忽略环境降级/待机判断）
#   "auto" 默认启用；环境不适用时降级或待机（默认值）
#   "off"  禁用
modules:
  audit: auto
  placeholders: auto
  menus: auto
  chat: auto
  economy: auto
  claims: auto
  tools: auto
  auth: auto

commands:
  aliases: true          # 注册 /home、/tpa、/co 等常用别名
  allow_conflicts: false # 别名冲突时是否强制注册

language: zh_cn
debug: false
```

### 7.2 模块配置：`config/pi/<module>.yml`

```yaml
# config/pi/audit.yml
storage:
  type: sqlite          # sqlite | mysql
retention_days: 30

log:
  blocks: true
  containers: true
  commands: true
  sessions: false

rollback:
  max_blocks_per_operation: 100000
  require_confirmation: true
```

```yaml
# config/pi/economy.yml
provider: auto          # auto | virtual | lightmans | impactor
currency:
  name: 金币
  symbol: "G"
  decimals: 2
starting_balance: 100
allow_negative: false
```

配置格式采用 YAML（插件服主熟悉、适合菜单层级结构）；由 core 的配置服务统一加载与校验，模块不直接读文件。完整 schema 见 [contracts/config.md](../contracts/config.md)。

### 7.3 重载

`/pi reload`：

- 重新读取主配置与所有模块配置。
- 对 `auto` 模块重新执行环境检测。
- 对运行期可应用的变更立即生效；需要重启的变更在命令输出中逐条列出。
- 重载期间不删除数据、不重置经济余额、不重建注册表。

## 8. 命令与权限

命令树：

```
/pi status                          # 所有模块状态、降级/待机原因、最近错误
/pi modules list
/pi modules set <id> on|auto|off
/pi reload
/pi audit lookup ...
/pi audit rollback ...
/pi menu open <id> [player]
...
```

权限节点：

| 节点 | 作用 | 默认 |
|---|---|---|
| `pi.admin` | 管理命令总入口 | OP |
| `pi.module.<id>.manage` | 单个模块开关 | OP |
| `pi.audit.lookup` | 查询审计记录 | OP |
| `pi.audit.rollback` | 执行回滚 | OP |
| `pi.menu.open.<id>` | 打开指定菜单 | 按菜单配置 |

权限抽象：

- 优先接 LuckPerms（MIT）API。
- 没有 LuckPerms 时，回退到 NeoForge 权限处理 / OP 等级。
- 模块只依赖 `PermissionService`，不直接引用 LuckPerms 类。

别名冲突策略：

- 默认注册 `home`、`spawn`、`warp`、`tpa`、`back`、`rtp`、`co` 等常用别名。
- 检测到同类别名已存在（如 FTB Essentials、其他管理模组）时，记录警告，并按配置决定是否让位。
- `commands.aliases = false` 可关闭全部别名，只保留 `/pi ...`。

完整命令与权限契约见 [contracts/commands-permissions.md](../contracts/commands-permissions.md)。

## 9. 环境感知：降级与待机

`auto` 模式下的判定规则。结果分为 `ACTIVE`（可能带降级标记：模块仍运行，但关闭部分子功能）与 `STANDBY`（不执行业务）。两者都不卸载命令、不删除数据。

### 9.1 auth（登录认证）

- 检测 `server.usesAuthentication()`（`online-mode=true`）。
- 正版验证开启时进入 `STANDBY`，原因：`online-mode=true`。
- 离线服（`online-mode=false`）正常启用。
- 显式 `mode = "on"` 可强制启用，但日志会给出风险警告。

### 9.2 economy（经济）

- 检测已加载的经济提供者：Lightman's Currency、Impactor、其他已注册的 `EconomyService`。
- `provider = "auto"`：
  - 检测到外部经济 → 进入适配模式（只读写外部账户，不重复记账），模块保持 `ACTIVE`，`/pi status` 显示 `provider=lightmans (adapter)`。
  - 未检测到 → 使用内置虚拟经济。
- 避免「双经济」：同一服务器只允许一个记账源；适配模式下内置虚拟账户禁用。

### 9.3 chat（聊天格式）

- 检测 TAB 或其他聊天格式模组。
- 检测到 TAB → 关闭格式子功能（`format=off`），模块保持 `ACTIVE`，禁言 / 昵称等审核功能继续；`/pi status` 显示降级原因。
- 未检测到 → 启用内置格式（前缀 / 后缀来自 LuckPerms 或内置权限组）。

### 9.4 claims（领地）

- 检测 OPAC、FTB Chunks 等已有圈地系统。
- 检测到 → 模块保持 `ACTIVE`，`providerId` 指向外部；自带创建 / 删除命令禁用，只读外部圈地数据做 flags 与保护判断；`/pi status` 显示 `provider=opac (own claiming off)`。
- 未检测到 → 启用自带圈地。
- 不主动删除或迁移外部圈地数据。

### 9.5 状态展示

`/pi status` 必须给出可直接定位的原因：

```
Module         Mode   State     Degraded  Reason
audit          auto   ACTIVE    no        -
placeholders   auto   ACTIVE    no        -
menus          auto   ACTIVE    no        -
chat           auto   ACTIVE    yes       format=off (TAB)
economy        auto   ACTIVE    yes       provider=lightmans (adapter)
claims         auto   ACTIVE    yes       provider=opac (own claiming off)
tools          auto   ACTIVE    no        -
auth           auto   STANDBY   no        online-mode=true
```

## 10. 数据与存储

- 默认 SQLite（`world/pi/pi.db`，随世界目录备份）；MySQL 可选。
- 表按模块前缀命名：`pi_audit_blocks`、`pi_economy_accounts`、`pi_claims_claims`。
- 模块只能写自己的表；跨模块读取通过 core 服务接口，不直接读对方的表。
- 迁移：`pi_schema_version` 表 + 每个模块的迁移链；启动时按版本执行，只前进不回退。
- 禁用模块不删除数据；保留期清理由模块自己的配置控制（如审计 30 天）。
- 破坏性操作（回滚、清理）需要二次确认与独立权限。
- 完整 schema 见 [contracts/data.md](../contracts/data.md)。

## 11. 依赖、失败隔离与降级

依赖解析：

1. 读取各模块声明的 `hardRequires` / `softRequires`。
2. 检查硬依赖是否 `ACTIVE`；不满足则本模块 `DISABLED` / `STANDBY`，原因写入状态。
3. 检测循环依赖，启动失败并输出明确链路（如 `menus -> economy -> menus`）。
4. 按拓扑排序初始化；同层按 `priority` 与 `id` 稳定排序。

失败隔离：

- 每个生命周期调用由 `ModuleManager` 包裹，捕获 `Exception`，标记 `FAILED`，记录模块 id 与堆栈。
- 硬依赖失败 → 依赖方级联禁用；软依赖失败 → 降级运行。
- 事件处理器内部必须 try/catch，禁止异常穿透到其他模块或服务器主循环。
- `/pi status` 展示 `FAILED` 模块与最近一次错误摘要；完整堆栈写日志。
- 单个模块 `FAILED` 不影响服务器启动，也不影响其他模块。

降级矩阵：

| 场景 | 行为 |
|---|---|
| economy 未启用，menus 启用 | menus 的经济相关按钮禁用并提示，其余菜单正常 |
| placeholders 未启用，chat 启用 | chat 使用内置基础变量，记录降级日志 |
| TAB 存在，chat 启用 | chat 格式关闭，审核功能保留 |
| OPAC 存在，claims 启用 | v1 进入 STANDBY（适配器待办），避免双重保护 |
| 外部经济存在，economy 启用 | v1 进入 STANDBY（适配器待办），避免双记账 |

## 12. 模块清单（v1）

| id | 功能 | 默认 mode | 硬依赖 | 软依赖 | 环境行为 | 阶段 |
|---|---|---|---|---|---|---|
| audit | 审计 / 回滚 | auto | - | economy | - | P0 |
| placeholders | 占位符引擎 | auto | - | - | - | P0 |
| menus | 服务端菜单 | auto | - | placeholders / economy | - | P0 |
| chat | 聊天格式 | auto | - | placeholders | TAB 存在 → 格式关闭（降级） | P0 |
| economy | 经济 + 商店 | auto | - | placeholders | 外部经济存在 → v1 STANDBY（适配器待办） | P0（v1 已实现） |
| claims | 领地 / 区域 flags | auto | - | economy | OPAC / FTB Chunks 存在 → v1 STANDBY（适配器待办） | P1（v1 内部已实现） |
| tools | MOTD / 背包查看 / 排行榜 / 礼包 | auto | - | placeholders / economy | - | P1 |
| auth | 登录认证 | auto | - | - | online-mode=true → 待机 | P1 |
| commands | 基础命令 / 传送 | auto | - | placeholders | FTB Essentials 冲突别名 → 降级 | P0（v1 已实现） |
| rpg | 技能 / 职业 | off | - | economy / placeholders | - | P2（不在 v1） |

说明：v1 的默认值是 `auto`，即「装了就全部启用」；`rpg` 属于玩法类模块，默认关闭，避免改变服务器平衡。`commands` 已按 P0 实现 v1（34 条命令），契约见 [commands.md](../contracts/commands.md)。

## 13. 外部集成与适配

| 外部项目 | 许可证 | 检测 / 集成方式 | 降级 |
|---|---|---|---|
| LuckPerms | MIT | `ModList` 检测 + 官方 API（compileOnly） | OP / NeoForge 权限 |
| OPAC | LGPL-3.0 | `ModList` + API；读取圈地数据 | 自带圈地 |
| Lightman's Currency | Apache-2.0 | `ModList` + API；作为经济后端 | 内置虚拟经济 |
| Impactor | MIT | `ModList` + API；经济接口 | 内置虚拟经济 |
| TAB | Apache-2.0 | `ModList` 检测；聊天格式让位 | 内置格式 |
| KubeJS | LGPL-3.0 | `ModList` 检测；事件 / API 暴露 | 无 |
| FTB 全系 | All Rights Reserved | 仅 `ModList` 检测 + 反射 / 公开 API，软兼容 | 不依赖 |
| WorldEdit / Chunky / spark | GPL-3.0 | 仅运行时可选依赖，不捆绑 | 不依赖 |

约束：

- 所有适配器都实现 core 的接口（`PermissionService`、`EconomyService`、`ClaimProvider`、`PlaceholderService`），模块不感知具体实现。
- 外部模组缺失、版本不匹配或 API 调用失败时，自动降级并记录日志，不抛到主流程。
- 不把 FTB 代码打进 jar，不修改其行为，不承诺其 API 稳定性。
- 完整契约见 [contracts/integrations.md](../contracts/integrations.md)；模块与对标插件/降级规则见 [contracts/module-plugin-map.md](../contracts/module-plugin-map.md)。

## 14. 交付与拆分路径

v1：

- 只发布 `bundle.jar`，内部包含全部模块。
- 配置文件自动生成，默认全部 `auto`。
- 提供 `/pi status` 与 `/pi modules` 作为服主的统一入口。

后续按需拆分：

- 同一套源码产出单模块 jar（如 `pi-audit.jar`），依赖 `pi-core`。
- `bundle` 可用 Jar-in-Jar 或整合包形式聚合；单模块 jar 供只想装部分功能的服主使用。
- `pi-api` 可单独发布，供第三方模组做集成；v1 不承诺第三方模块加载。

版本策略：

- `core` 定义 `apiVersion`（semver）。
- 模块声明兼容的 `apiVersion` 范围。
- `bundle` 锁定一组已验证的模块版本。
- 模块 id 与数据表前缀一经发布不再变更。

## 15. 测试矩阵

| # | 场景 | 期望 |
|---|---|---|
| 1 | 默认全 `auto` 启动 | 全部 ACTIVE（除 auth 待机），无异常 |
| 2 | 逐个模块 `off` | 命令存在但返回「模块已禁用」，无报错，其他模块正常 |
| 3 | 硬依赖被关闭 | 依赖方级联禁用并给出原因 |
| 4 | 软依赖缺失 | 降级运行，日志有记录 |
| 5 | 在线模式 + auth | auth STANDBY，原因 `online-mode=true` |
| 6 | 安装 LC / Impactor + economy | economy 适配模式，不重复记账 |
| 7 | 安装 TAB + chat | chat 格式关闭，TAB 格式正常，禁言可用 |
| 8 | 安装 OPAC + claims | claims 只读 OPAC，自带创建命令禁用 |
| 9 | 运行期开关（有玩家在线） | 监听器注销 / 重注册正确，命令状态正确 |
| 10 | `/pi reload` | 可热应用项立即生效；需重启项明确列出 |
| 11 | 模块初始化抛异常 | 该模块 FAILED，依赖方禁用，服务器继续启动 |
| 12 | 禁用 → 重启 → 启用 | 数据完整，迁移正常 |
| 13 | 与 FTB Essentials 命令别名冲突 | 检测并警告，按配置让位，无重复注册 |
| 14 | 审计批量写入 | 无明显 tick 峰值，异步队列生效 |

## 16. 风险与未决问题

1. **配置格式**：已定为 YAML；如后续需要 TOML，可在 core 配置层扩展，不影响模块。
2. **命令别名冲突**：FTB Essentials、其他管理模组可能占用 `home` / `tpa` / `spawn`；需要明确的让位规则与配置项。
3. **双圈地系统**：claims 与 OPAC / FTB Chunks 共存时的数据边界必须明确，v1 选择「检测到外部圈地就只读外部数据、自带创建命令关闭」。
4. **双经济系统**：适配模式必须保证只有一个记账源；需要防止菜单 / 商店绕过适配层直接写内置账户。
5. **权限默认值**：NeoForge 权限默认与 LuckPerms 的语义差异，需要在 `PermissionService` 层统一。
6. **FTB 软兼容**：ARR 且 API 不稳定，适配器要隔离在独立包内，失败只降级。
7. **模块数量与维护成本**：模块越多，测试矩阵越大；v1 控制在 8 个模块内。
8. **热重载边界**：有玩家在线时重载配置的风险需要提示；涉及 schema 的变更一律要求重启。

## 附录 A：模块实现草图（audit）

```java
package dev.pi.module.audit;

public final class AuditModule implements PiModule {

    @Override
    public String id() { return "audit"; }

    @Override
    public Set<String> softRequires() { return Set.of("economy"); }

    @Override
    public void onRegister(ModuleContext ctx) {
        var storage = ctx.storage().namespace("audit");
        ctx.commands().register(new AuditCommand(ctx, storage, ctx.config()));
    }

    @Override
    public void onEnable(ModuleContext ctx) {
        var storage = ctx.storage().namespace("audit");
        storage.migrate();
        ctx.events().register(this, new AuditListeners(ctx, storage, ctx.config()));
        ctx.scheduler().repeatOnServer(20, () -> storage.flush());
    }

    @Override
    public void onDisable(ModuleContext ctx) {
        ctx.scheduler().cancelAll(this);
        ctx.events().unregisterAll(this);
    }
}
```

## 附录 B：`/pi status` 输出

```
PI Suite 1.0.0 (api 1.0)
Module         Mode   State     Degraded  Reason
audit          auto   ACTIVE    no        -
placeholders   auto   ACTIVE    no        -
menus          auto   ACTIVE    no        -
chat           auto   ACTIVE    yes       format=off (TAB)
economy        auto   ACTIVE    yes       provider=lightmans (adapter)
claims         auto   ACTIVE    yes       provider=opac (own claiming off)
tools          auto   ACTIVE    no        -
auth           auto   STANDBY   no        online-mode=true
```

## 附录 C：决策记录

- 2026-12-04：确定采用「单 jar 集成、内部模块化、默认 auto、环境感知」；auth / economy / chat 接受环境行为，可显式 `on` 覆盖。
- 2026-12-04：FTB 全系 ARR，仅做可选软兼容；权限底座优先 LuckPerms（MIT），圈地优先 OPAC（LGPL-3.0），经济适配 Lightman's Currency（Apache-2.0）/ Impactor（MIT）。
- 2026-12-04：配置格式定为 YAML；生命周期采用 `onRegister`（所有模块）/ `onEnable`（ACTIVE）/ `onDisable`。
- 2026-12-04：环境不适用分两类：auth 待机；economy / chat / claims 降级（模块仍 ACTIVE，子功能关闭或改为适配）。
- 2026-12-05：骨架实现完成并验证：Gradle 8.8 + NeoForge 21.1.265 + ModDevGradle 2.0.148；`/pi status`、`/pi modules set`、auth 在线模式待机、干净停服均实测通过。
- 2026-12-05：SnakeYAML 采用 shade 进 mod 输出而不是 JarJar；dev 运行使用 classes 目录时，JarJar 依赖对 mod 模块不可见。
- 2026-12-05：audit MVP 完成：方块放置/破坏、容器开闭差异、命令（敏感命令脱敏）记录；SQLite `world/pi/pi.db`；`/pi audit lookup` 支持玩家/动作/时间/半径/页码；单方块回滚已实测。容器回滚、保留期清理、批量回滚、会话记录尚未实现。
- 2026-12-05：命令注册器新增 `registerSubcommand`，模块子命令挂到 `/pi` 下；控制台/RCON 的 audit 查询走同步路径以保证输出。SQLite driver 与 SnakeYAML 一起 shade，jar 约 12 MB。
- 2026-12-05：容器快照回滚完成并实测：完整 ItemStack（含组件）按 before/after 逐槽存储；冲突检测比较当前容器与 after；不一致默认拒绝，`confirm force` 强回滚；只恢复容器，不回收玩家物品。
- 2026-12-05：保留期清理完成并实测：`retention_days` 自动清理 + `/pi audit purge [<duration>] [confirm]`，按 5000 条分批删除并写入 purge 记录。
- 2026-12-05：批量回滚完成并实测：至少一个筛选条件；最新优先、默认上限 100；容器冲突默认跳过，`--force` 强制；rollback 记录与原记录标记正确。
- 2026-12-05：audit v1 收尾：会话上下线记录（默认关闭）、经济流水镜像监听（`PiEconomyPostTransactionEvent`，等待 economy 模块发布）；启动回归通过。MySQL、玩家背包回收、实体/掉落物追踪不在 v1。
- 2026-12-05：placeholders v1 完成并验证：内置玩家/服务器占位符、economy_balance、缓存/递归/长度配置、`/pi placeholders list|parse`；`pi:claims_count` 待 ClaimProvider 计数 API。
- 2026-12-05：commands 定为 P0；实现排在 placeholders 之后，契约见 [commands.md](../contracts/commands.md)。
- 2026-12-05：commands v1 完成（34 条命令）：家、传送点、tpa、back、rtp、top/jump、信息、实用工具、tppos/tphere、fly/god/heal/feed/speed；数据落表、控制台回归与 warps 持久化验证通过。真实玩家流程待客户端实测。
- 2026-12-05：menus v1 完成：`menus.yml` + `menus/*.yml`、默认 main 菜单、占位符、动作/条件、点击冷却、`PiMenuOpenEvent`、`/pi menu reload`；菜单加载与 reload 验证通过，GUI 点击待客户端实测。