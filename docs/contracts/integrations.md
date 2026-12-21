# 外部集成契约

- 版本：v0.1
- 状态：Draft

## 1. 总则

- 外部集成是**可选**能力；任何外部模组缺失、版本不匹配、API 异常都不得影响 core 与其他模块。
- 适配器位于 `dev.pi.integration.<name>`，模块只依赖 core 接口（`PermissionService` / `EconomyService` / `ClaimProvider`）。
- 检测使用 `IntegrationRegistry.isLoaded(modId)`；不得在检测时触发目标模组类加载。
- 开放源码许可的模组可用 `compileOnly` 依赖；ARR 项目（FTB）只用 `ModList` + 反射 / 公开 API，不进入编译期依赖。
- 适配器初始化失败：服务标记 `isAvailable() == false`，模块降级或待机；记录一次 WARN，不反复重试（`/pi reload` 时重试）。
- 不把任何外部模组的代码打进 jar；不修改外部模组数据。

## 2. 适配矩阵

| 外部项目 | 许可证 | 检测 id | 集成方式 | 提供接口 | 失败降级 |
|---|---|---|---|---|---|
| LuckPerms | MIT | `luckperms` | 官方 API（compileOnly） | `PermissionService` | OP / NeoForge 权限 |
| Open Parties and Claims | LGPL-3.0 | `openpartiesandclaims` | 官方 API（compileOnly） | `ClaimProvider` | 自带圈地 |
| Lightman's Currency | Apache-2.0 | `lightmanscurrency` | 官方 API（compileOnly） | `EconomyService` | 内置虚拟经济 |
| Impactor | MIT | `impactor` | 官方 API（compileOnly） | `EconomyService` | 内置虚拟经济 |
| TAB | Apache-2.0 | `tab` | 仅检测 | 无（格式让位） | 内置聊天格式 |
| KubeJS | LGPL-3.0 | `kubejs` | 可选 API / 事件 | 无（扩展点） | 无 |
| FTB Essentials | ARR | `ftbessentials` | 仅检测 + 反射 | 无（冲突让位） | 无 |
| FTB Chunks | ARR | `ftbchunks` | 仅检测 + 反射 | `ClaimProvider`（只读） | 自带圈地 |
| FTB Ranks | ARR | `ftbranks` | 仅检测 + 反射 | `PermissionService`（可选） | LuckPerms / OP |
| WorldEdit / Chunky / spark | GPL-3.0 | 各自 id | 仅运行时检测，不捆绑 | 无 | 无 |

## 3. LuckPerms

- 通过官方 API 读取：玩家权限、前缀、后缀、OP 等级。
- 监听 LuckPerms 的缓存更新事件，刷新本地缓存。
- 权限节点统一由 `PermissionService` 暴露；模块不得直接引用 LuckPerms 类。
- LuckPerms 不可用时：回退 NeoForge 权限处理 / OP；`providerId = "vanilla"`。
- 版本范围：以 5.4.x 为基线，运行时记录版本；未知版本 WARN 但尝试使用。

**v1 状态（2026-12-21）**

- 已实现 `dev.pi.integration.luckperms.LuckPermsAdapter`（API 5.4，`compileOnly` 本地 jar）：`PlayerAdapter<ServerPlayer>` 读取 `CachedPermissionData` 与 `CachedMetaData`。
- 仅在 `ModList.isLoaded("luckperms")` 且 `permissions.yml` 的 `provider != vanilla` 时通过反射加载适配器；缺失/初始化失败回退内置显示组与 OP，记一次 WARN。
- `has`：LuckPerms `TRUE/FALSE` 为准，`UNDEFINED` 回退 OP 2+；API 异常按未定义回退。
- `prefix/suffix`：LuckPerms 非空值优先；空值按 `fallback_builtin` 回退 `permissions.yml` 内置显示组（OP 红名/普通绿名/称号）。
- 未在真实 LuckPerms 模组环境实机验证（当前 dev 服未安装 LuckPerms）；反射路径与回退逻辑有待外部环境验证。
- 缓存更新：当前直接读取 LuckPerms 的 `CachedData`（LuckPerms 自身维护缓存），未额外监听事件；`/pi reload` 重新解析配置并重建适配器。

## 4. Open Parties and Claims

- **v1 状态（2026-12-05）**：OPAC / FTB Chunks 只读适配器尚未实现。`auto` 下检测到外部圈地时 claims 模块 `STANDBY`，避免双重保护；显式 `provider: internal` 仍使用内部圈地。
- 只读接入（后续）：读取区块归属、信任列表、flags。
- 检测到 OPAC 时 claims 模块保持 `ACTIVE`，但自带圈地创建/删除命令禁用，`providerId = "opac"`，`/pi status` 显示 `provider=opac (own claiming off)`。
- 不迁移、不修改 OPAC 数据。
- OPAC 不可用或 API 异常：回退自带圈地（`providerId = "internal"`），记录 WARN。

## 5. Lightman's Currency / Impactor

- 作为经济后端适配；`EconomyService` 的变更操作映射到外部账户。
- **v1 状态（2026-12-05）**：LC / Impactor 适配器尚未实现。`auto` 下检测到任一外部经济时 economy 模块 `STANDBY`，避免与外部双记账；显式 `provider: virtual` 仍走内置实现。
- 检测到外部经济时，economy 模块不写内置账户表；`pi_economy_transactions` 是否镜像外部流水由 `economy.mirror_transactions` 控制（默认 true）。
- 外部提供者不支持转账时，`transfer` 返回 `UNSUPPORTED`，不模拟成功。
- 同时检测到多个经济提供者：按配置 `provider` 指定优先；`auto` 下优先 Impactor（API 层）再 LC；记录选择原因。
- 外部提供者初始化失败：回退内置虚拟经济（若 `provider=auto`），并 WARN。

## 6. TAB

- 仅检测，不写 TAB 配置。
- TAB 存在时，chat 模块的格式功能关闭（`format=off`），避免双重前缀；禁言、昵称等审核功能继续。
- `/pi status` 显示 `format=off (TAB)`。
- 不桥接 TAB 的占位符体系（v1）；如后续需要，单独设计。

## 7. KubeJS

- 可选：向 KubeJS 暴露 core 事件与服务（通过 KubeJS API 或反射）。
- KubeJS 缺失时无影响。
- v1 不承诺脚本 API 稳定性；文档标注为实验性。

## 8. FTB 系列（ARR）

- 仅 `ModList` 检测 + 反射；不 `compileOnly`、不打包、不改源码。
- 适配器放在独立包，类加载失败只影响该适配器。
- 支持范围：
  - FTB Chunks：只读 `ClaimProvider`（若可通过反射稳定访问；否则视为不可用）。
  - FTB Ranks：可选 `PermissionService` 提供者（优先级低于 LuckPerms）。
  - FTB Essentials：仅做命令别名冲突检测与让位，不做 API 集成。
- API 不稳定或版本不匹配：禁用该适配器，回退默认实现，WARN。
- 不承诺兼容性；每次 FTB 大版本更新需重新验证。

## 9. GPL 项目（WorldEdit / Chunky / spark）

- 仅运行时可选依赖；不链接进核心、不捆绑分发。
- 需要时通过命令或反射触发（如 spark 性能分析），缺失则提示。
- 不与这些项目共享代码。

## 10. 失败与重试

- 适配器 `init()` 失败：`isAvailable=false`，模块降级/待机；记录一次 WARN。
- `/pi reload` 或服务器重启时重试一次；不做后台轮询重试。
- 外部 API 调用异常：捕获并返回 `UNAVAILABLE` / 安全默认值；同一适配器每分钟最多记录一条 WARN（防刷屏）。

## 11. 验收

1. 未安装任何外部模组时，全部模块可独立运行（内置实现）。
2. LuckPerms 存在时权限、前缀、后缀生效；移除后回退 OP，不崩溃。
3. OPAC 存在时 claims 使用 OPAC 数据，自带创建命令禁用（v1 待办：当前进入 STANDBY）。
4. LC / Impactor 存在时经济走适配器，内置账户不记账（v1 待办：当前进入 STANDBY）。
5. TAB 存在时聊天格式让位，禁言仍可用。
6. FTB 模组存在或缺失都不影响启动；适配器失败只降级。
7. 外部 API 抛异常不会穿透到主循环。