# 契约索引与通用约定

- 版本：v1.0-rc（软冻结）
- 日期：2026-12-04
- 适用：v1（NeoForge 1.21.1，Java 21，服务端）
- 状态：软冻结；SPI / core 接口 / 数据表 / 命令权限不再随意改动，骨架验证后可转 v1.0

## 1. 契约清单

| 文档 | 内容 | 状态 |
|---|---|---|
| [module-spi.md](module-spi.md) | 模块 SPI、生命周期、注册与开关语义 | Draft |
| [core-services.md](core-services.md) | 权限、经济、占位符、领地、存储、调度、命令/事件注册 | Draft |
| [events.md](events.md) | 对外事件、线程、取消语义 | Draft |
| [config.md](config.md) | YAML 配置结构、校验、重载 | Draft |
| [data.md](data.md) | 数据库、表结构、迁移、保留期 | Draft |
| [commands-permissions.md](commands-permissions.md) | 命令树、参数、权限节点、别名策略 | Draft |
| [integrations.md](integrations.md) | LuckPerms / OPAC / LC / Impactor / TAB / FTB 适配契约 | Draft |
| [compatibility.md](compatibility.md) | 版本、侧、已测模组、冲突与支持范围 | Draft |
| [modules.md](modules.md) | 每个模块的行为契约与验收标准 | Draft |
| [commands.md](commands.md) | commands 模块（EssentialsX 核心子集）契约 | Draft |
| [worlds.md](worlds.md) | 多世界生命周期、runtime-first 后端、每世界 GameRules 覆盖与预注册池兜底 | Draft（待 spike） |
| [essentialsx-coverage-matrix.md](essentialsx-coverage-matrix.md) | EssentialsX 功能覆盖矩阵与归属 | Draft |
| [module-plugin-map.md](module-plugin-map.md) | 模块与对标插件、模组替代、降级规则 | Draft |

## 2. 通用约定

### 2.1 关键字

- **必须（MUST）**：实现不符合即视为契约违约。
- **应当（SHOULD）**：除非有明确理由，否则必须遵守；偏离需在代码或文档中说明。
- **可以（MAY）**：可选能力。

### 2.2 包结构与命名

| 包 | 用途 |
|---|---|
| `dev.pi.api` | 公开 API：SPI、服务接口、事件、类型 |
| `dev.pi.core` | 内部实现：注册器、配置、存储、调度 |
| `dev.pi.module.<id>` | 模块实现（audit / menus / ...） |
| `dev.pi.integration.<name>` | 外部适配器（luckperms / opac / lightman / tab / ftb） |

- Mod id 工作名：`pi`（发布前核查唯一性）。
- 命令根：`/pi`。
- 模块 id：小写、无空格、稳定；发布后不改名。
- 权限节点：`pi.<module>.<action>`；管理节点 `pi.admin`、`pi.module.<id>.manage`。

### 2.3 线程模型

- 默认：所有 API 调用在 **服务端主线程**。
- 显式标记 `@AsyncSafe` 的读取接口可在异步线程调用。
- 存储、审计落盘、外部回调等 I/O 必须走 `Scheduler.async`。
- **禁止**在主线程执行阻塞 I/O、长事务、网络请求。
- 事件处理器一律在主线程执行，必须短小；耗时操作转异步。

### 2.4 空值与错误

- 服务对象始终非空；用 `isAvailable()` 判断当前是否可用。
- 可选结果用 `Optional<T>`；集合返回值不得为 `null`。
- 业务失败用返回值表达（如 `EconomyResult`、`boolean`）。
- 基础设施 / 编程错误抛 `PiException`（非受检），携带 `ErrorCode`。
- 模块生命周期与事件处理器**不得**让异常穿透到服务器主循环。

### 2.5 配置与数据

- 配置文件：YAML，UTF-8，扩展名 `.yml`。
- 数据库：默认 SQLite，路径 `world/pi/pi.db`；可选 MySQL。
- 金额：`BIGINT` 最小货币单位，禁止浮点。
- 时间：`BIGINT` epoch 毫秒。

### 2.6 版本

- `apiVersion` 采用 semver：`MAJOR.MINOR.PATCH`。
- 模块声明兼容范围，例如 `[1.0,2.0)`。
- 破坏性变更必须提升 `MAJOR`，并提供迁移说明。

## 3. 已确定决策

| 日期 | 决策 | 原因 |
|---|---|---|
| 2026-12-04 | 单 jar 集成、内部模块化 | 交付简单，保留拆分可能 |
| 2026-12-04 | 默认 `auto`、环境感知：auth 待机；economy / chat / claims 降级 | 满足「默认全开」，避免在线模式、双经济、双圈地、聊天格式冲突 |
| 2026-12-04 | 注册常驻、行为可关 | 规避 Brigadier 注销与注册表 ID 问题 |
| 2026-12-04 | 配置统一用 YAML | 菜单层级结构、插件服主习惯 |
| 2026-12-04 | 生命周期：onRegister（全部）/ onEnable（ACTIVE）/ onDisable | 命令常驻与可重复开关 |
| 2026-12-04 | 服务非空 + `isAvailable()` | 避免 null 分支 |
| 2026-12-04 | 金额用最小单位 `BIGINT` | 避免浮点误差 |
| 2026-12-05 | economy v1 只实现内置虚拟经济；检测到 LC/Impactor 时 STANDBY | 外部适配器尚未实现，先避免双记账 |
| 2026-12-05 | tools v1 增加 `pi_tools_kit_cooldowns`（原计划不建表） | 礼包冷却需跨重启保留 |
| 2026-12-05 | claims v1 只实现内部圈地；检测到 OPAC/FTB Chunks 时 STANDBY | 外部适配器未实现，先避免双重保护 |

## 4. 待决问题

1. Mod id `pi` 的唯一性（发布前核查；必要时改为 `pisuite`）。
2. 本项目自身许可证（MIT / Apache-2.0 / 其他）。
3. 菜单动作集合是否在 v1 支持 `give_item`（当前建议只走命令）。
4. 外部适配器的最低支持版本（LuckPerms / OPAC / LC / Impactor / TAB）。
5. 是否在 v1 提供 `pi-api` 给第三方模组（当前：不承诺）。

## 5. 契约变更流程

1. 修改契约文档并提升文档版本。
2. 标注影响面：API、配置、数据、命令、兼容性。
3. 破坏性变更需在 `apiVersion` 中体现。
4. 实现与测试以契约为准；契约未覆盖的行为不得对外承诺。