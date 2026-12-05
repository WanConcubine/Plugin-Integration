# 模块与对标插件映射

- 版本：v1.0
- 日期：2026-12-05
- 用途：功能对标、覆盖度评估、降级/待机决策
- 关联：[模块行为契约](modules.md)、[外部集成契约](integrations.md)、[兼容性](compatibility.md)

## 1. 先说明

- 「对标插件」是**功能参考**，不是运行依赖。我们不复刻插件代码，也不做 Bukkit 兼容层。
- 纯模组服不会加载 Bukkit 插件，因此降级判断基于 **NeoForge 模组**（`ModList` 检测），不是检测插件。
- 插件名用于回答「这个模块到底替代了什么」以及「哪些能力我们没覆盖」。
- 模块状态以 [modules.md](modules.md) 为准。

## 2. 模块映射

| 模块 | 主对标插件 | 次要对标 | 模组侧替代 / 适配 | 降级 / 待机规则 | v1 |
|---|---|---|---|---|---|
| audit | CoreProtect（方块/容器审计回滚） | Prism（审计回滚）、InventoryRollbackPlus（玩家背包回滚，未覆盖） | 无成熟 NeoForge 替代；Ledger 仅 Fabric | 无外部替代，保持 ACTIVE；不做玩家背包回滚 | 完成 |
| placeholders | PlaceholderAPI（占位符） | MiniPlaceholders（Paper 轻量占位符） | 无 NeoForge 统一替代；TAB 自带占位符体系 | 始终 ACTIVE；v1 不与 TAB 做占位符桥接 | 完成 |
| menus | DeluxeMenus（配置驱动菜单） | TrMenu（中文社区菜单）、ChestCommands（旧） | 无 | 始终 ACTIVE | 完成 |
| chat | EssentialsXChat（聊天格式）、EssentialsX（msg/nick） | ChatControl（聊天审核）、DeluxeChat（旧） | TAB（玩家列表/计分板，格式让位） | TAB 存在 → `format=off`（降级），禁言/昵称保留 | 完成 |
| economy | Vault（经济抽象） | EssentialsX（经济子功能）、CMI（经济子功能）；QuickShop-Hikari / EconomyShopGUI（商店） | Lightman's Currency、Impactor（经济 API） | 检测到 LC/Impactor → v1 STANDBY（适配器待办）；商店 v1 为内置 GUI 商店 | 完成 |
| claims | WorldGuard（区域 flags） | GriefPrevention / Residence / Lands / Towny（圈地） | Open Parties and Claims（OPAC）、FTB Chunks（圈地数据） | OPAC / FTB Chunks 存在 → v1 STANDBY（适配器待办）；内部圈地可用 | 完成 |
| tools | MiniMOTD（MOTD）、Maintenance（维护模式）、InvseePlusPlus（查看背包）、PlayerKits 2（礼包）、ajLeaderboards（排行榜） | EnderChest（末影箱查看，同类实现） | 无统一模组替代 | 始终 ACTIVE；子功能独立开关 | 完成 |
| worlds | Multiverse-Core（多世界）、Multiverse 规则/传送 | CMI / Essentials 多世界子功能 | 原版 datapack 维度；Multiworld 模组（仅检测） | v1 runtime-first；最小预注册池兜底；外部多世界模组存在时 WARN/让位 | 规划（待 spike） |
| auth | AuthMe（登录认证） | LoginSecurity | EasyAuth（NeoForge 支持有限，未采用） | `online-mode=true` → STANDBY；离线服 ACTIVE | 完成 |
| commands（计划） | EssentialsX（基础命令/传送/信息） | CMI（基础命令）、FTB Essentials（模组替代） | FTB Essentials（ARR，仅软兼容） | 冲突别名跳过，模块降级；不硬依赖 | P0，v1 完成 |
| rpg（后续） | mcMMO（技能） | Jobs Reborn（职业）、AuraSkills、MMOCore | 无成熟 NeoForge 对应 | 默认 `off`；未来按需启用 | 未实现 |

## 3. core 服务映射

| core 服务 | 主对标 | 模组侧替代 / 适配 | 降级规则 |
|---|---|---|---|
| 权限 | LuckPerms | LuckPerms（NeoForge，MIT）、FTB Ranks（ARR） | LuckPerms 存在 → 适配；否则 OP；FTB Ranks 仅可选软兼容 |
| 经济 API | Vault | Impactor（MIT）、Lightman's Currency（Apache-2.0） | 外部经济存在 → 适配；否则内置虚拟经济 |
| 占位符 | PlaceholderAPI | 无统一替代 | 见 placeholders 模块 |
| 命令注册 | EssentialsX / CMI | FTB Essentials（ARR） | 由 commands（计划）模块处理；冲突别名跳过，见 [commands.md](commands.md) |

## 4. 降级 / 待机触发

| 触发条件 | 模块 | 行为 |
|---|---|---|
| `online-mode=true` | auth | STANDBY |
| 检测到 TAB | chat | 格式关闭，审核保留 |
| 检测到 Lightman's Currency / Impactor | economy | 适配外部经济，内置账户关闭 |
| 检测到 OPAC / FTB Chunks | claims | 只读外部圈地，自带创建命令关闭 |
| LuckPerms 缺失 | core 权限 | 回退 OP / NeoForge 权限 |
| 外部适配器初始化失败 | 对应模块 | 降级到内置实现或待机，记录 WARN |

降级必须满足：

1. 不删除数据。
2. 不重复记账 / 不重复圈地。
3. `/pi status` 显示原因（`degraded=true` 或 `STANDBY`）。
4. 外部 API 异常不穿透主循环。

## 5. 覆盖缺口（对标了但 v1 不做）

| 对标能力 | 来源 | 说明 |
|---|---|---|
| 玩家背包回滚 | InventoryRollbackPlus | 需要回收玩家物品，复制风险与离线处理复杂，v1 不做 |
| 实体 / 掉落物追踪 | CoreProtect / Prism | v1 不做 |
| MySQL 存储 | CoreProtect | v1 仅 SQLite |
| 箱子商店 | QuickShop-Hikari | v1 仅内置 GUI 商店 |
| 全息字 | DecentHolograms | v1 不做 |
| 2FA / 邮箱找回 | AuthMe | v1 不做 |
| RPG 技能/职业 | mcMMO / Jobs | v1 不做 |
| FTB Essentials 基础命令 | FTB Essentials | 当前无 commands 模块；未来做时软兼容让位 |

## 6. 维护规则

- 新增模块必须在本表增加一行：主对标、次要对标、模组替代、降级规则、v1 状态。
- 插件名保持官方写法；中文仅作功能说明，不造新译名。
- 对标变化时同步 [modules.md](modules.md) 的实现状态与 [compatibility.md](compatibility.md) 的兼容矩阵。
- 本表不是许可证依据；实际依赖仍以 [integrations.md](integrations.md) 为准。