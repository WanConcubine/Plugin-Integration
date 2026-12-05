# 常用 Minecraft 服务端插件调研（面向纯模组服集成模组）

- 项目：Plugin-Integration（目标②：服务端常用插件集成模组，替代插件功能）
- 调研日期：2026-12-04
- 调研口径：Bukkit / Spigot / Paper 插件生态；目标平台暂按 **NeoForge 1.21.1 纯模组服**（无混合端、无 Bukkit API）评估
- 数据来源：bStats（opt-in 服务器统计）、SpigotMC 资源下载榜、Hangar API、Modrinth API、MC百科 / FTB 官网，采集时间均为 2026-12-04
- 说明：本报告是「热度 + 替代现状 + 缺口」调研，不是功能规格；版本兼容结论来自元数据核对，落地前仍需实测

## 0. 结论先行

1. 插件生态的「常用」高度集中。按 bStats 服务器数，前 20 名覆盖了命令、权限、占位符、保护、聊天、世界管理、审计、经济、运维的全部管理面。
2. 纯模组服已经不是空白。FTB Essentials / Chunks / Ranks / Teams / Quests、LuckPerms（NeoForge）、WorldEdit、TAB、BlueMap、spark、Chunky、Open Parties and Claims、Lightman's Currency 等已经覆盖大部分「开服必备」。
3. 真正的缺口集中在 5 类：**审计回滚、占位符统一层、服务端菜单、Vault 式经济抽象、聊天格式化**。它们在插件侧使用量很高（PlaceholderAPI 62k 服务器、Vault 42k、CoreProtect 30k、DeluxeMenus 16k、EssentialsXChat 21k），而 NeoForge 1.21.1 上没有成熟替代。
4. 建议定位为「缺口优先 + 开源栈自持 + FTB 可选兼容」。FTB 全系是 All Rights Reserved（GitHub 源码公开但无标准开源许可，属于 source-available），不能 fork、内置或抄实现，只能做运行时软兼容；核心价值不要建立在 FTB 上。权限用 LuckPerms（MIT），圈地可改用 OPAC（LGPL-3.0），经济可接 Lightman's Currency（Apache-2.0），显示层用 TAB（Apache-2.0）。
5. 建议先做 2 周 spike：CoreProtect 类审计 MVP（方块 / 容器 / 命令 + SQLite + `/co rollback`），同时打通 LuckPerms、TAB、OPAC 的权限与数据接口（FTB 仅做可选兼容验证），用真实整合包验证。

## 1. 热度：bStats 服务器使用量 Top 20

bStats 只统计自愿上报的服务器，但仍是目前最直接的「多少服在跑」口径。已剔除 Paper / Geyser / Floodgate 等「服务端实现」条目。

| # | 插件 | 功能域 | 服务器数 | 玩家数 |
|---|---|---|---|---|
| 1 | PlaceholderAPI（占位符 API） | 占位符 / 变量 | 61,975 | 133,265 |
| 2 | EssentialsX（基础命令套件） | 命令 / 经济 / 管理 | 61,536 | 76,475 |
| 3 | packetevents（数据包库） | 协议 / 依赖库 | 59,012 | 142,151 |
| 4 | WorldEdit（世界编辑） | 建造 / 世界管理 | 56,628 | 71,257 |
| 5 | WorldGuard（区域保护） | 保护 / 区域规则 | 53,471 | 104,742 |
| 6 | TAB Reborn（玩家列表 / 计分板） | 显示 / UI | 46,693 | 100,887 |
| 7 | Chunky（区块预生成） | 世界管理 / 运维 | 45,122 | 56,896 |
| 8 | SkinsRestorer（皮肤修复） | 皮肤 / 账号 | 43,737 | 64,251 |
| 9 | ProtocolLib（协议库） | 协议 / 依赖库 | 42,962 | 81,072 |
| 10 | Vault（权限 / 经济 / 聊天抽象层） | 经济 / 抽象 API | 42,440 | 75,307 |
| 11 | Multiverse-Core（多世界） | 世界管理 | 42,269 | 62,029 |
| 12 | ItemNBTAPI（NBT 库） | 数据 / 依赖库 | 41,190 | 93,298 |
| 13 | FastAsyncWorldEdit（异步世界编辑） | 建造 / 性能 | 38,036 | 88,746 |
| 14 | CoreProtect（方块 / 容器审计与回滚） | 审计 / 回滚 | 30,132 | 68,871 |
| 15 | EssentialsXSpawn（出生点管理） | 传送 / 出生点 | 27,279 | 47,144 |
| 16 | GSit（坐 / 躺 / 爬） | 互动 / 趣味 | 24,000 | 53,387 |
| 17 | Skript（脚本） | 脚本 / 自动化 | 20,933 | 43,590 |
| 18 | EssentialsXChat（聊天格式） | 聊天 | 20,636 | 14,760 |
| 19 | Grim（反作弊） | 反作弊 | 20,187 | 54,432 |
| 20 | DecentHolograms（全息字） | 显示 | 19,628 | 47,155 |

第 21–50 名（服务器数）：Citizens 18,136、Npc Plugin by OliverHD 17,035、BlueMap 16,111、DeluxeMenus 15,997、DiscordSRV 15,733、AuthMe 15,027、FancyHolograms 14,953、InvseePlusPlus 13,894、VaultUnlocked 11,101、MythicMobs 10,790、ImageFrame 10,366、ajLeaderboards 9,832、GriefPrevention-legacy 9,632、ItemEdit 9,517、Multiverse-Inventories 9,446、Instantrestock 8,594、SkBee 8,492、Multiverse-Portals 8,173、Shopkeepers 7,739、VoidGen 7,720、InventoryRollbackPlus 7,528、EconomyShopGUI 7,372、PlayerKits 7,172、BetterRTP 7,034、ClickVillagers 7,021、Vulcan 6,510、MiniMOTD 6,461、LibsDisguises 6,413、PlayerPoints 6,079、HeadDatabase 5,688。

补充：LuckPerms、ViaVersion 不使用 bStats，因此不在以上榜单；它们的热度需用其他口径（见下）。

## 2. 其他口径的热度交叉验证

### 2.1 SpigotMC 全时下载榜（Top 19）

ViaVersion 824 万、EssentialsX 593 万、Simple Tpa 561 万、Set Home 391 万、Vault 366 万、ProtocolLib 351 万、LoginSecurity 324 万、LifeSteal 291 万、One Player Sleep 255 万、EconomyShopGUI 249 万、GSit 231 万、NametagEdit 224 万、PlaceholderAPI 218 万、ZNPCs 204 万、Multiverse-Core 166 万、TreeCapitator 166 万、AuthMeReloaded 162 万、ClearLagg 154 万、FastAsyncWorldEdit 143 万。

注意：全时下载量会被上线年份放大，只适合判断「长期刚需」，不适合判断当前活跃度。

### 2.2 Hangar（Paper 官方插件平台）下载榜

ViaBackwards 77.8 万、ViaVersion 53.9 万、ViaRewind 25.5 万、Essentials 11.6 万、WorldEdit 10.2 万、Geyser 8.7 万、Chunky 8.3 万、SkinsRestorer 7.7 万、Floodgate 7.6 万、Simple Voice Chat 7.1 万、GSit 5.3 万、CoreProtect 4.1 万、BlueMap 3.7 万、Multiverse-Core 3.4 万、TabTPS 3.2 万、FastAsyncWorldEdit 3.1 万、Maintenance 2.9 万、ProtocolLib 2.9 万、Grim 2.8 万、PlaceholderAPI 2.6 万、MiniMOTD 2.3 万。

### 2.3 Modrinth 插件类下载榜（节选）

VeinMiner 1.10 亿、Simple Voice Chat 7889 万、Let Me Despawn 2619 万、Chunky 2095 万、JourneyMap 1581 万、WorldEdit 1225 万、LuckPerms 319 万、ViaVersion 364 万、SkinsRestorer 188 万、Geyser 160 万、TAB 141 万、WorldGuard 107 万、EssentialsX 97.4 万、Multiverse-Core 93.1 万、Grim 85.7 万、CoreProtect 62.1 万、BlueMap 59.8 万、DiscordSRV 55.9 万。

注意：Modrinth 的 plugin 类目包含跨平台模组（VeinMiner、JourneyMap 等），不能直接当「纯服务端插件」榜。

## 3. 功能域矩阵：插件代表 vs 纯模组服替代（NeoForge 1.21.1）

覆盖度标记：高 = 有成熟模组且版本可用；中 = 可用但能力不完整或碎片化；低 = 只有小项目或没有成熟实现。

| 功能域 | 代表插件（热度） | NeoForge 1.21.1 替代 | 覆盖度 | 判断 |
|---|---|---|---|---|
| 基础命令 / 传送 | EssentialsX 61.5k、EssentialsXSpawn 27.3k、Simple Tpa 561 万下载、Set Home 391 万下载 | FTB Essentials（home / spawn / warp / tpa / back / rtp 等，1.21.1 可用） | 高 | 不重写，可做命令别名与配置统一 |
| 权限与元数据 | LuckPerms（Modrinth 319 万）、FTB Ranks | LuckPerms 官方 NeoForge 构建（5.4.x，标注 1.21.1，需实测）；FTB Ranks | 高 | 不重写，做适配层 |
| 占位符 / 变量 | PlaceholderAPI 62.0k（服务器数第一） | 无统一模组方案；FTB XMod Compat 集成的对象不含 PlaceholderAPI | 低 | **P0 缺口** |
| 世界编辑 / 生成 | WorldEdit 56.6k、FAWE 38.0k、Chunky 45.1k、Multiverse-Core 42.3k、BlueMap 16.1k | WorldEdit（NeoForge）、Chunky、Multiworld、BlueMap；FAWE 无 NeoForge 版 | 高 | 不重写；FAWE 差异在报告外单列 |
| 领地 / 保护 | WorldGuard 53.5k（+Extra Flags 4.8k）、GriefPrevention 9.6k、Residence 1.1k、Towny 1.7k | FTB Chunks、Open Parties and Claims（OPAC）覆盖「圈地」；WorldGuard 式区域 flags 无成熟替代 | 中 | P1：做 flags 兼容层 |
| 聊天 / 社交 | TAB 46.7k、EssentialsXChat 20.6k、DiscordSRV 15.7k | TAB（NeoForge 5.2.0）；Mc2Discord；聊天格式化只有零散能力（FTB Essentials 昵称） | 中 | P0 / P1 |
| 审计 / 回滚 | CoreProtect 30.1k、InventoryRollbackPlus 7.5k | 无成熟 NeoForge 实现；仅有极小的 CervLogger / AquaGuard 等 | 低 | **P0 缺口** |
| 经济 / 商店 | Vault 42.4k、QuickShop-Hikari 4.6k、Shopkeepers 7.7k、EconomyShopGUI 7.4k、PlayerPoints 6.1k | Impactor（经济 API）、Lightman's Currency（实体货币）、SDM Shop (Legacy)（商店）、Simple Economy（小型） | 中 | P0 / P1：Vault 式抽象 + 箱子商店 |
| 菜单 / GUI | DeluxeMenus 16.0k | 无服务端菜单模组 | 低 | **P0 / P1 缺口** |
| 管理工具 | SkinsRestorer 43.7k、DecentHolograms 19.6k、InvseePlusPlus 13.9k、ajLeaderboards 9.8k、Shopkeepers 7.7k、PlayerKits 7.2k、MiniMOTD 6.5k | SkinsRestorer（NeoForge）；其余零散或缺失 | 低-中 | P1：打包小工具 |
| 脚本 / 自动化 | Skript 20.9k | KubeJS（能力更强，生态不同） | 高 | 不重写 |
| NPC / 自定义怪物 | Citizens 18.1k、MythicMobs 10.8k、ZNPCs 204 万下载 | Easy NPC；MythicMobs 无模组对应（KubeJS 可部分替代） | 中 | P2 |
| 登录认证 | AuthMe 15.0k、LoginSecurity 324 万下载 | Sol's AuthLogin、Login Security - Panda、NullPass 等小型项目 | 低 | P2（仅离线服） |
| 反作弊 | Grim 20.2k、Vulcan 6.5k | Pixel's AntiCheat 1.9 万下载、Fiw AntiCheat 1.1 万、NeoAC 极小 | 中 | 集成，不自研 |
| 基岩 / 跨版本 | Geyser 63.3k、Floodgate 70.8k、ViaVersion 824 万下载 | Geyser / Floodgate 有 NeoForge 构建；ViaVersion 无 NeoForge，需代理层 | 高 / 低 | 不做（跨版本走代理） |
| 性能 / 清理 | spark、ClearLagPlusPlus 2.8k | spark、ItemClearLag、TCT ClearLag | 高 | 不做 |

### 3.1 替代模组核查明细（Modrinth：1.21.1 + neoforge 版本存在）

| 模组 | 定位 | 许可证 | 1.21.1 / NeoForge | 备注 |
|---|---|---|---|---|
| FTB Essentials | 基础命令 / 传送 | All Rights Reserved | 有（MC百科 / FTB 官网） | 与 FTB Ranks 联动，覆盖 home / warp / tpa / back / spawn / rtp |
| FTB Chunks | 区块认领 / 保护 | All Rights Reserved | 有 | 1.21.1 可用；与 FTB XMod Compat 配合做 KubeJS / LuckPerms / Ranks 集成 |
| FTB Ranks | 权限 / 组 | All Rights Reserved | 有 | 与 FTB Chunks 权限节点联动 |
| FTB Teams / Quests | 团队 / 任务 | All Rights Reserved | 有 | 已占据整合包生态 |
| FTB XMod Compat | 跨模组集成 | All Rights Reserved | 有 | 集成 KubeJS、FTB Ranks / LuckPerms、Waystones、Game Stages、JEI / REI、Item Filters；不含 PlaceholderAPI / Vault |
| LuckPerms | 权限 | MIT | 官方 NeoForge 构建，5.4.139（2024-08，标注 1.21.1） | 需实测新版本兼容 |
| WorldEdit | 世界编辑 | GPL-3.0 | 7.3.5（2024-07） | 官方 NeoForge 构建；仅运行时依赖 |
| BlueMap | 网页地图 | MIT | 5.3（2024-07） | 官方 NeoForge 构建 |
| spark | 性能分析 | GPL-3.0 | 1.10.97（2024-08） | 官方 NeoForge 构建；仅运行时依赖 |
| Chunky | 区块预生成 | GPL-3.0 | 1.4.16（2024-06） | 官方 NeoForge 构建；仅运行时依赖 |
| TAB | 玩家列表 / 计分板 | Apache-2.0 | 5.2.0（2025-04） | 有 NeoForge 构建 |
| Open Parties and Claims | 圈地 / 保护 | LGPL-3.0 | 0.23.x（2024-07） | NeoForge 1.21 可用 |
| Lightman's Currency | 实体货币经济 | Apache-2.0 | 2.2.x（2024-08） | NeoForge 1.21 可用 |
| Impactor | 经济 API | MIT | 5.3.0（2024-12） | NeoForge 1.21.1 |
| SDM Shop (Legacy) | 商店 / 经济 | Academic Free License 2.1 | 1.21.1 版本存在 | 需核对条款；名字带 Legacy，维护状态待确认 |
| Multiworld | 多世界 | LGPL-3.0 | 1.21.1 版本存在 | 作者自述「Multiverse for Fabric & Forge」 |
| Mc2Discord | Discord 联动 | Apache-2.0 | 1.21.1 版本存在 | 覆盖 DiscordSRV 的核心场景 |
| Easy NPC | NPC | MIT | 5.5.x（2024-09） | 覆盖 Citizens 的常见场景 |
| KubeJS | 脚本 / 事件 | LGPL-3.0 | 2101.7.0（2024-08） | 可替代 Skript 的大部分场景 |
| ItemClearLag | 清理掉落物 | MIT | 1.21.1 版本存在 | ClearLag 的轻量替代 |
| Pixel's AntiCheat | 反作弊 | MIT | 1.21.1 版本存在 | 1.9 万下载，成熟度低于 Grim |
| Sol's AuthLogin | 登录 | All Rights Reserved | 1.21.1 版本存在 | 仅 2.5 千下载，不建议直接依赖 |

许可证提醒：FTB 全系（Essentials / Chunks / Ranks / Teams / Quests / XMod Compat / Library）在 CurseForge 标注 All Rights Reserved，GitHub 仓库虽然公开，但没有标准开源许可证（source-available），不能复制、修改或再分发。运行时依赖或调用其公开 API 通常可行，但 API 无稳定性承诺，也无法自行修复其问题。因此 FTB 只能作为「可选兼容目标」，不能作为核心依赖。

### 3.2 明确没有 NeoForge 1.21.1 成熟替代的插件

- CoreProtect（30.1k 服务器）及同类回滚审计
- PlaceholderAPI（62.0k 服务器）
- DeluxeMenus（16.0k 服务器）及同类服务端菜单
- Vault（42.4k 服务器）的「统一经济 / 权限 / 聊天抽象」
- EssentialsXChat（20.6k 服务器）的聊天格式化
- WorldGuard（53.5k 服务器）的「区域 flags / 规则」
- AuthMe（15.0k 服务器）的成熟登录认证
- MythicMobs（10.8k 服务器）的自定义怪物 / 技能框架
- mcMMO（3.7k 服务器）/ Jobs 类 RPG 技能与职业
- 跨版本 ViaVersion（服务端侧）

## 4. 集成模组优先级建议

定位建议：**缺口优先，桥接已有生态**（FTB / LuckPerms / TAB / OPAC / LC），不重写成熟模组。

### P0：核心价值，先做

| 模块 | 对标插件 | 理由 | 复杂度 |
|---|---|---|---|
| 审计与回滚 | CoreProtect（30.1k） | 缺口最大、边界清晰、纯服务端可实现；模组服对「熊孩子 / 误操作」同样刚需 | L |
| 占位符引擎 | PlaceholderAPI（62.0k，第一） | 所有 UI / 聊天 / 菜单 / 计分板的上游依赖；纯模组服没有替代 | M |
| 服务端菜单 | DeluxeMenus（16.0k） | 配置驱动 GUI 是插件服的管理入口；NeoForge GUI API 可实现 | M |
| 经济抽象 + 箱子商店 | Vault（42.4k）、QuickShop（4.6k） | 经济是商店、任务、菜单的底座；现有模组碎片化，需要一个 Vault 式接口 | L |
| 聊天格式化 | EssentialsXChat（20.6k） | 与 TAB / LuckPerms 前缀打通即可覆盖大部分场景 | S-M |

### P1：高价值增强

| 模块 | 对标插件 | 理由 | 复杂度 |
|---|---|---|---|
| 区域 flags | WorldGuard（53.5k） | FTB Chunks / OPAC 已有圈地，缺「区域规则」（PvP、刷怪、进入、爆炸等） | M |
| 管理工具包 | Invsee++、PlayerKits、ajLeaderboards、MiniMOTD、DecentHolograms | 单点小、组合价值高，适合打包 | S（每个） |
| 登录认证 | AuthMe（15.0k） | 仅离线 / 混合服需要；安全敏感，需单独审计 | M |
| 计分板 / 列表扩展 | TAB（46.7k） | TAB 已有 NeoForge 构建，优先集成而不是重写 | S |

### P2：差异化 / 后置

| 模块 | 对标 | 说明 |
|---|---|---|
| RPG 技能 / 职业 | mcMMO、Jobs | 缺口明确，但工作量大、受众偏特定玩法 |
| 自定义怪物 / 技能 | MythicMobs | KubeJS 可覆盖一部分；完整框架成本高 |
| 反作弊 | Grim、Vulcan | 已有 Pixel's / Fiw；建议集成或代理层解决，不自研 |
| 世界 / 地图 / 预生成 | Multiverse、BlueMap、Chunky | 已有模组，重写无收益 |

### 不做

- 基础命令：FTB Essentials 已覆盖，但它是 ARR；若坚持全开源依赖栈，改为自研最小命令集（home / spawn / warp / tpa / back / rtp / kit），否则只做可选软依赖
- 权限：LuckPerms（MIT）作为底座；FTB Ranks（ARR）仅可选兼容
- 圈地本体：OPAC（LGPL-3.0）作为底座；FTB Chunks（ARR）仅可选兼容
- 世界编辑 / 多世界 / 网页地图 / 区块预生成（已有官方 NeoForge 构建）
- 基岩互通（Geyser / Floodgate 已有 NeoForge 构建）
- 脚本（KubeJS 已覆盖）
- 跨版本（ViaVersion 走 Velocity 代理层）
- 皮肤（SkinsRestorer 已有 NeoForge 构建）

## 5. 技术实现要点

1. **事件映射**：用 NeoForge 事件总线替代 Bukkit 事件。审计模块至少覆盖方块破坏 / 放置、容器交互、实体击杀、玩家登录 / 登出、命令执行；注意 `BlockEvent.BreakEvent` 与模组方块（registry id）的兼容。
2. **权限适配**：优先接 LuckPerms API 与 FTB Ranks API，保留 vanilla op fallback；权限节点命名沿用插件习惯（如 `audit.rollback`、`menu.open.<id>`），降低迁移成本。
3. **经济适配**：定义 Vault 式接口（balance / withdraw / deposit / transfer / format），适配 Impactor、Lightman's Currency、SDM Shop，并提供内置虚拟货币作为默认实现；避免与现有经济模组同时记账。
4. **占位符引擎**：语法对齐 PAPI 的 `%namespace:key%`；内置玩家 / 世界 / 经济 / 统计占位符；开放 API 给其他模组与 KubeJS；与 TAB 的占位符体系做桥接。
5. **存储**：SQLite 默认、MySQL 可选；审计表按维度 / 坐标 / 时间 / 玩家建索引；异步队列 + 批量写入；设置保留期与清理任务。
6. **配置与命令**：YAML 配置（贴近插件习惯），首版不做热重载；命令别名与帮助对齐 Essentials / CoreProtect 的常用写法，降低学习成本。
7. **模组内容互操作**：插件的 `Material` 枚举问题在模组侧天然不存在（用 registry / ItemStack），这是集成模组相对「插件兼容层」的结构性优势，应在审计、商店、菜单中充分利用。
8. **兼容与冲突**：与 FTB XMod Compat 共存；不要同时接管 FTB Chunks 的圈地数据；经济模块要检测已装经济模组并让位或适配。
9. **多加载器**：先 NeoForge 1.21.1；若后续要 Fabric，用 Architectury / Multiloader 模板，核心逻辑与平台代码分离。
10. **许可证与依赖策略**：ARR 限制的是复制、修改、再分发，不禁止运行时依赖；但不能 fork、内置或抄实现，且 API 无稳定性承诺。GPL 项目（WorldEdit / Chunky / spark）只做运行时可选依赖，不捆绑、不链接进核心；LGPL 项目（OPAC / Multiworld / KubeJS）可运行时依赖，修改其代码需开源修改部分。

| 项目 | 许可证 | 策略 |
|---|---|---|
| FTB Essentials / Chunks / Ranks / Teams / Quests / XMod Compat | All Rights Reserved | 仅 compileOnly + 运行时检测，软兼容；不进核心依赖 |
| LuckPerms | MIT | 权限底座，可依赖 |
| OPAC | LGPL-3.0 | 圈地底座，可依赖 |
| Lightman's Currency | Apache-2.0 | 经济后端候选 |
| Impactor | MIT | 经济 API 候选 |
| TAB | Apache-2.0 | 显示层，可依赖 |
| BlueMap | MIT | 地图，可依赖 |
| Multiworld | LGPL-3.0 | 多世界，可依赖 |
| Mc2Discord | Apache-2.0 | Discord 联动，可依赖 |
| Easy NPC | MIT | NPC，可依赖 |
| KubeJS | LGPL-3.0 | 脚本，可依赖 |
| spark / Chunky / WorldEdit | GPL-3.0 | 仅运行时可选依赖，不捆绑 |
| SDM Shop | Academic Free License 2.1 | 先核对条款，不作为默认依赖 |
| Sol's AuthLogin | All Rights Reserved | 不依赖，只参考交互 |

（EssentialsX、CoreProtect 等插件本身为 GPL 系：只做行为对标，不复制代码。）

## 6. 与目标①的对比结论

- 目标①（插件兼容层）是「横向广」：Bukkit / Spigot / Paper API + 事件 + NMS + 生态长尾，没有收敛点；Cardboard 做了 6 年仍 Beta。
- 目标②（常用插件集成模组）是「纵向选做」：每个模块边界清楚、可独立交付、可验收；且能利用模组侧的类型系统处理模组内容。
- 但②也不能「全量重写」：FTB / LuckPerms / TAB / WorldEdit / BlueMap 已占据生态（其中 FTB 全系 ARR，只能软兼容），重复实现会制造冲突。最优解是「缺口模块自研 + 开源底座 + FTB 可选兼容」。

## 7. 待确认

1. 目标平台是否确定为 **NeoForge 1.21.1**？若改为 1.21.11 / 26.x，需重新核对模组版本矩阵。
2. 定位是否采用 **「缺口优先 + 桥接 FTB」**（推荐），还是坚持「独立全家桶」？
3. 是否需要离线服登录认证与反作弊？这两块安全敏感、成本高，建议单独立项。
4. 是否接受对 FTB 系列 / LuckPerms 的硬依赖？接受则开发量显著下降，但会绑定整合包生态。
5. 是否坚持「全开源依赖栈」？若坚持，基础命令与圈地需自研或改用 OPAC 等开源实现，FTB 仅保留可选兼容。

## 8. 建议的下一步（2 周 spike）

模块化与开关机制的详细设计见 [docs/design/module-system.md](file:///Users/kaifengcrt/Projects/Plugin-Integration/docs/design/module-system.md)。

1. 搭 NeoForge 1.21.1 工程骨架：core（权限 / 经济 / 占位符 / 配置 / 命令）+ audit 模块。
2. 实现审计 MVP：方块破坏 / 放置、容器取放、命令记录；SQLite 存储；`/audit lookup` 与 `/audit rollback`。
3. 打通 LuckPerms（MIT）、TAB（Apache-2.0）、OPAC（LGPL-3.0）、Lightman's Currency（Apache-2.0）的 API，验证权限节点、占位符、圈地与经济读写；FTB 仅做可选兼容验证。
4. 用 2–3 个真实整合包做回归：FTB 系、Create 系、纯原版增强系，观察冲突与性能。
5. 根据 spike 结果决定 P0 后续顺序（占位符 vs 菜单 vs 经济）。

## 附录：数据源

- bStats 插件榜与数据接口：<https://bstats.org/plugin-list>、<https://bstats.org/api/v1/datatable>、<https://bstats.org/docs/rest-api>
- SpigotMC 资源下载榜：<https://www.spigotmc.org/resources/categories/spigot.4/?order=download_count>
- Hangar API：<https://hangar.papermc.io/api/v1/projects?limit=25&offset=0&sort=-downloads>
- Modrinth API：<https://api.modrinth.com/v2/search>、<https://api.modrinth.com/v2/project/{slug}/version>
- FTB Essentials（MC百科）：<https://www.mcmod.cn/class/3202.html>
- FTB Chunks（MC百科）：<https://www.mcmod.cn/class/3201.html>
- FTB Ranks（MC百科）：<https://www.mcmod.cn/class/3200.html>
- FTB XMod Compat（MC百科）：<https://m.mcmod.cn/class/11414.html>
- FTB 官网 Mods 列表：<https://www.feed-the-beast.com/mods>
- 常见插件清单参考：<https://www.jiyueip.com/article/14365>、<https://m.bilibili.com/opus/1188369110972497925>、<https://cloudzy.com/ja/blog/best-minecraft-plugins/>

## 附：口径与误差说明

- bStats 是 opt-in 统计，样本偏向使用 metrics 的服务器；LuckPerms、ViaVersion 等未上报，不能据此判断它们「不常用」。
- SpigotMC 下载量是全时累计，老插件占优；Hangar 与 Modrinth 更接近当前分发，但 Modrinth 的 plugin 类目混入跨平台模组。
- 版本兼容结论来自 Modrinth 元数据与 MC百科 / FTB 官网，仅代表「存在标注支持 1.21.1 的构建」，不代表功能完整或与所有整合包兼容。
- 所有热度数据为 2026-12-04 快照，后续会变化。