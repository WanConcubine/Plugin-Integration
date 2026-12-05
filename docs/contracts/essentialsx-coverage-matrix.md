# EssentialsX 覆盖矩阵

- 版本：v0.1 草案
- 日期：2026-12-05
- 对标：EssentialsX 2.x（官方自述 160+ 命令）
- 相关：[commands 模块契约](commands.md)、[模块与对标插件映射](module-plugin-map.md)

## 1. 口径

EssentialsX 是一个套件，不是一个插件。GitHub 仓库当前包含：

`Essentials`（核心）、`EssentialsChat`、`EssentialsSpawn`、`EssentialsAntiBuild`、`EssentialsProtect`、`EssentialsGeoIP`、`EssentialsDiscord`、`EssentialsDiscordLink`、`EssentialsXMPP`。

本矩阵**不逐条罗列 160 命令**，而是按功能域归类。归属原则：

1. **原版已有优先**：1.21.1 已有的命令不重复实现。
2. **现有模块优先**：经济归 economy、聊天归 chat、保护归 claims、礼包/查看背包归 tools。
3. **commands 模块只做剩余的非原版日常命令**：家、传送点、传送请求、返回、随机传送、信息、轻量实用工具。
4. **长尾明确不做**：告示牌、GeoIP、XMPP、PowerTool、KittyCannon 等。

状态：

- `v1`：目标 commands v1 实现。
- `委托`：使用原版命令或现有模块，不重复实现。
- `后续`：功能保留，但不进 commands v1。
- `不做`：明确不覆盖。

## 2. 覆盖矩阵

### 2.1 传送与位置

| EssentialsX 能力 | 代表命令 | 归属 | 状态 | 说明 |
|---|---|---|---|---|
| 家 | `/home` `/sethome` `/delhome` `/listhomes` | commands | v1 | 数量上限、跨世界、冷却 |
| 传送点 | `/warp` `/setwarp` `/delwarp` `/warps` | commands | v1 | 每个 warp 可配权限 |
| 出生点 | `/spawn` | commands | v1 | 世界出生点 |
| 设置出生点 | `/setspawn` | 原版 | 委托 | 使用 `/setworldspawn` |
| 玩家传送请求 | `/tpa` `/tpahere` `/tpaccept` `/tpdeny` `/tptoggle` | commands | v1 | 超时、跨世界规则 |
| 返回 | `/back` | commands | v1 | 死亡/传送前位置 |
| 随机传送 | `/rtp` | commands | v1 | 安全落点、世界边界 |
| 顶部/跳跃 | `/top` `/jump` | commands | v1 | 安全落点 |
| 管理员传送 | `/tp` `/tphere` `/tppos` `/tpall` | 原版 / commands | 委托 / v1（tppos、tphere） | 原版 `/tp` 到**实体**可跨维度；坐标跨维度用 `/execute in <dim> run tp`；EssentialsX `/tppos <x> <y> <z> [world]` 是便利语法，commands v1 补 `/tppos` / `/tphere`；`/tpall` 后续 |
| 附近/深度 | `/near` `/depth` | commands | 后续 | 低优先 |

### 2.2 信息与社交

| EssentialsX 能力 | 代表命令 | 归属 | 状态 | 说明 |
|---|---|---|---|---|
| 在线列表 | `/list` | 原版 | 委托 | 不重复 |
| 玩家信息 | `/whois` | commands | v1 | 在线玩家信息 |
| 最后在线 | `/seen` | commands | v1 | 上下线时间 |
| 暂离 | `/afk` | commands | v1 | 状态与占位符 |
| 延迟 | `/ping` | commands | v1 | 玩家延迟 |
| 私聊/回复 | `/msg` `/reply` | 原版 / chat | 委托/v1 | `/reply` 归 chat |
| 邮件 | `/mail` | chat | 后续 | 不做 v1 |
| 昵称 | `/nick` | chat | v1 | chat 模块 |
| 忽略/社交监控 | `/ignore` `/socialspy` | chat | 后续 | v1 不做 |
| 聊天格式 | prefix/suffix/format | chat | v1 | TAB 存在时让位 |

### 2.3 物品与背包

| EssentialsX 能力 | 代表命令 | 归属 | 状态 | 说明 |
|---|---|---|---|---|
| 垃圾桶 | `/trash` | commands | v1 | 服务端虚拟容器 |
| 帽子 | `/hat` | commands | v1 | 主手物品换到头盔槽 |
| 补满 | `/more` | commands | v1 | 主手堆叠补满 |
| 修复 | `/repair` | commands | v1 | 手/全部，权限控制 |
| 工作台 | `/workbench` | commands | v1 | 打开服务端合成界面 |
| 末影箱/查看背包 | `/enderchest` `/invsee` | tools | v1 | tools 已覆盖 |
| 礼包 | `/kit` `/kits` | tools | v1 | tools 已覆盖 |
| 原版物品/经验 | `/give` `/item` `/clear` `/effect` `/enchant` `/xp` | 原版 | 委托 | 不重复 |
| 头颅/光照/PowerTool | `/skull` `/light` `/powertool` | commands / 不做 | 后续/不做 | v1 不做 |

### 2.4 管理与审核

| EssentialsX 能力 | 代表命令 | 归属 | 状态 | 说明 |
|---|---|---|---|---|
| 踢出/封禁/解封 | `/kick` `/ban` `/pardon` | 原版 | 委托 | 不重复 |
| 临时封禁 | `/tempban` | commands | 后续 | v1 不做 |
| 禁言 | `/mute` `/unmute` | chat | v1 | chat 已规划 |
| 监狱 | `/jail` `/unjail` | commands | 后续 | v1 不做 |
| 隐身 | `/vanish` | commands | 后续 | 涉及玩家列表/实体可见性 |
| 代执行 | `/sudo` | commands | 后续 | v1 不做 |
| 飞行/无敌/治疗/喂食/速度 | `/fly` `/god` `/heal` `/feed` `/speed` | commands | v1 | 轻量管理命令 |
| 游戏模式 | `/gamemode` | 原版 | 委托 | 不重复 |

### 2.5 经济、商店、保护、其他

| EssentialsX 能力 | 代表命令/模块 | 归属 | 状态 | 说明 |
|---|---|---|---|---|
| 经济 | `/balance` `/pay` `/eco` `/baltop` | economy | v1 | v1 虚拟经济已完成；外部适配待办 |
| 商店 | `/sell` 等 | economy | 后续 | v1 为 GUI 商店 |
| 保护 | AntiBuild / Protect / 出生点保护 | claims | 部分 | v1 内部圈地 + 5 类 flags；OPAC 适配待办 |
| 告示牌 | signs | 不做 | 不做 | 长尾 |
| GeoIP | EssentialsGeoIP | 不做 | 不做 | 长尾 |
| Discord | EssentialsDiscord | 不做 | 不做 | 使用模组 Mc2Discord |
| XMPP | EssentialsXMPP | 不做 | 不做 | 长尾 |
| 世界时间/天气 | `/time` `/weather` | 原版 | 委托 | 不重复 |
| 乐趣命令 | `/kittycannon` `/lightning` 等 | 不做 | 不做 | 长尾 |

## 3. 覆盖结论

- commands v1 已实现 **34 条命令**，覆盖 EssentialsX 日常使用面。
- 大量管理命令由 **1.21.1 原版**覆盖（tp、gamemode、ban、kick、give、time、weather 等），不重复实现。
- 经济、聊天、礼包、保护、查看背包继续由 **economy / chat / tools / claims** 负责。
- 明确不做：告示牌、GeoIP、Discord、XMPP、PowerTool、KittyCannon、临时封禁/监狱/隐身/代执行等长尾或高风险功能（后续可单独立项）。
- 对标不等于 160 条全量复刻；目标是「日常 80%」。

## 4. 模块决策

| 归属 | 模块 | 说明 |
|---|---|---|
| 家/传送点/传送请求/返回/随机传送/信息/实用工具 | **commands（计划）** | 新模块，见 [commands.md](commands.md) |
| 经济/商店 | economy | v1 虚拟经济已实现；外部适配待办 |
| 聊天/昵称/禁言 | chat | v1 已实现 |
| 礼包/末影箱/查看背包 | tools | v1 已实现 |
| 圈地/保护 | claims | v1 内部圈地已实现；OPAC/FTB 适配待办 |
| 原版命令 | vanilla | 不注册、不覆盖 |

## 5. 待确认

1. commands 模块优先级：已定 **P0**，实现排在 placeholders 之后。
2. 是否在 v1 加入 `/tempban`、`/vanish`、`/near`、`/depth`？
3. 传送/家/传送点是否引入 economy 费用（当前 v1 不用费用）。
4. FTB Essentials 同时存在时：默认跳过冲突别名（模块降级），还是整模块待机？

## 6. 来源

- [EssentialsX 官网](https://essentialsx.net/)：官方自述 160+ 命令。
- [EssentialsX Commands](https://essentialsx.net/commands)：命令索引。
- [EssentialsX GitHub](https://github.com/EssentialsX/Essentials)：模块目录（核心、Chat、Spawn、AntiBuild、Protect、GeoIP、Discord、DiscordLink、XMPP）。
- [EssentialsX README](https://github.com/EssentialsX/Essentials)：Vault / LuckPerms 依赖说明。
- [Minecraft Wiki /teleport](https://minecraft.wiki/w/Commands/teleport)：Java 1.18+ 可传送到其他维度的实体；坐标跨维度需 `/execute in <dimension> run tp`。