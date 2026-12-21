# 模块行为契约

- 版本：v0.1
- 状态：Draft
- 通用前提：所有模块遵守 [module-spi.md](module-spi.md)、[core-services.md](core-services.md)、[config.md](config.md)、[data.md](data.md)、[commands-permissions.md](commands-permissions.md)。
- 对标插件与降级规则见 [module-plugin-map.md](module-plugin-map.md)。
- `commands` 为下一阶段计划模块，契约见 [commands.md](commands.md)；EssentialsX 覆盖范围见 [essentialsx-coverage-matrix.md](essentialsx-coverage-matrix.md)。

## 1. audit（审计与回滚）

**范围**

- 记录：方块放置 / 破坏、容器取放、命令执行、玩家上下线（可关）。
- 查询：按玩家、动作、时间、半径、分页。
- 回滚：按记录 / 时间范围 / 玩家回滚方块与容器内容；回滚本身也记录。
- 保留期清理。

**非目标**

- 实体追踪、掉落物追踪、聊天记录（后续版本）。
- 跨维度批量重建。

**配置 `audit.yml`**

```yaml
storage:
  type: sqlite
  mysql: { host: 127.0.0.1, port: 3306, database: pi, username: pi, password: "" }
retention_days: 30
log:
  blocks: true
  containers: true
  commands: true
  sessions: false
  economy: true
rollback:
  max_blocks_per_operation: 100000
  require_confirmation: true
lookup:
  page_size: 10
```

**命令**

- `/pi audit lookup [--player] [--action] [--time] [--radius] [--page]`
- `/pi audit rollback <id> [confirm [force]]`
- `/pi audit rollback batch <filter>`（预览）
- `/pi audit rollback batch confirm <filter> [--force]`（执行）
- `/pi audit purge [<duration>] [confirm]`

**数据**

- `pi_audit_records`（见 [data.md](data.md)）。

**事件**

- 发布 `PiAuditRecordEvent`（入队时）。
- 软依赖 economy：经济变更可记录为 `economy_transaction`（配置开关）。

**依赖 / 待机**

- 无硬依赖；economy 缺失时不影响审计。

**实现状态（2026-12-05 MVP）**

- 已实现：方块放置/破坏、容器开闭差异、命令（登录/注册等敏感命令脱敏）记录；会话上下线（`sessions` 默认 false）；经济流水镜像监听（等待 economy 模块发布事件）；SQLite `world/pi/pi.db`；`/pi audit lookup` 支持 `--player` / `--action` / `--time` / `--radius` / `--page`；单方块回滚；容器完整 ItemStack 快照回滚（含组件/NBT）+ 冲突检测 + `confirm force`；保留期自动清理与 `/pi audit purge [<duration>] [confirm]`；批量回滚。
- 批量回滚：必须至少一个筛选条件（`--player` / `--action` / `--time` / `--radius`），默认最多处理 `rollback.batch_limit`（100）条，按最新记录优先应用；容器冲突默认跳过，`--force` 强制；成功后写入 rollback 记录并标记原记录。
- 容器回滚只恢复容器，不回收玩家物品；冲突检测比较当前容器与记录 `after` 快照，不一致时默认拒绝，避免覆盖后续操作。
- 控制台 / RCON 的查询同步返回；玩家命令异步查询后回主线程输出。
- v1 不包含：MySQL 存储、玩家背包回收、实体/掉落物追踪。

**验收**

1. 方块放置 / 破坏在 1 秒内可查。
2. 容器取放在 1 秒内可查，含物品快照。
3. 回滚前有预览与确认；回滚后状态恢复，重复回滚不产生二次效果。
4. 回滚操作本身可查（`action=rollback`）。
5. 禁用模块后停止写入；重新启用后继续，数据不丢。
6. 保留期清理按批执行，无 tick 峰值。
7. 模组方块使用注册 id 存储，回滚兼容。

## 2. placeholders（占位符）

**范围**

- 内置占位符：玩家名 / UUID / 维度 / 坐标、在线人数、经济余额、领地数量。
- 对外注册 API；模块卸载时自动清理。
- 聊天、菜单、命令输出统一使用 `%namespace_key%`。

**非目标**

- 不兼容 PlaceholderAPI 扩展 jar（Bukkit 插件无法加载）。
- v1 不做跨模组占位符自动发现。

**配置 `placeholders.yml`**

```yaml
cache_ticks: 1
max_recursion: 8
max_length: 256
unknown: ""
debug: false
world_names: {}          # 可选：维度可读名覆盖（%pi_player_world_name%）
# world_names:
#   "minecraft:overworld": "主世界"
#   "pi:spike_test": "测试维度"
```

**命令**

- `/pi placeholders list`
- `/pi placeholders parse <template> [player]`（含空格时模板用引号）

**实现状态（2026-12-05）**

- 已实现：玩家/服务器内置占位符；`pi:economy_balance`（economy 可用时）；`pi:claims_count`（claims 可用时）；缓存、递归、长度、unknown 配置；`/pi placeholders list` / `parse`；模块注册/注销；`reloadConfig` 现场重载。
- 2026-12-21：新增 `%pi_player_world_name%`（维度可读名：主世界/下界/末地，自定义维度美化路径，`world_names` 可覆盖）；`%pi_player_world%` 仍返回维度 id。
- 未实现：TAB 占位符桥接。

**依赖 / 待机**

- 无；始终可用。

**验收**

1. 内置占位符在玩家 / 控制台上下文解析正确。
2. 未知占位符返回空串，不抛异常。
3. 递归超过上限返回空串并 WARN。
4. 模块禁用后其注册的占位符全部失效。
5. 解析不执行 I/O，单次 < 1 ms。

## 3. menus（服务端菜单）

**范围**

- 配置驱动的箱子 GUI：标题、大小、物品、动作、条件。
- 动作：`command`（玩家身份）、`console`、`message`、`open_menu`、`close`、`sound`。
- 条件：权限、占位符比较、经济余额、模块状态。
- 占位符可用于标题 / 名称 / lore / 动作参数。

**非目标**

- 不做客户端 GUI。
- v1 不做物品给予动作（走命令）。

**配置 `menus.yml`**

```yaml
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
```

菜单物品（打开菜单的媒介）：

- 默认 `minecraft:compass`，通过物品 `custom_data.pi_menu_item=<菜单id>` 标记识别，不依赖显示名称；名称 / lore 支持占位符。
- 玩家主手或副手右键空气、方块或实体即打开目标菜单并取消原版交互（方块/实体交互优先被菜单物品拦截）。
- 菜单 id 保留字：`item`（被 `/menu item` 占用，加载时跳过并 WARN）。
- 允许丢弃（不做丢弃 / 移动拦截）；`menu_item.enabled=false` 时已有物品不再触发，`/menu item` 拒绝发放。
- `/menu item` 仅在玩家背包（含盔甲槽、副手与光标物品）中没有菜单物品时发放 1 个，避免重复刷取。
- 修改 `menu` 目标、材质、名称与 lore 只影响新发放 / 新领取的物品；旧物品仍按自身标记里的菜单 id 打开。

菜单文件 `menus/<id>.yml`：

```yaml
id: main
title: "&8主菜单"
size: 27
permission: pi.menu.main
open_sound: block.note_block.pling
items:
  shop:
    slot: 11
    material: minecraft:emerald
    name: "&a商店"
    lore: ["&7点击打开"]
    amount: 1
    actions:
      - type: open_menu
        menu: shop
  close:
    slot: 15
    material: minecraft:barrier
    name: "&c关闭"
    actions:
      - type: close
```

物品条件：

```yaml
conditions:
  - type: permission
    node: pi.menu.main.shop
  - type: placeholder
    placeholder: "%pi_economy_balance%"
    operator: ">="
    value: "100"
```

**命令**

- `/pi menu open <id> [player]`
- `/pi menu reload`
- 别名 `/menu <id>`
- 玩家：`/menu item`（背包中没有菜单物品时发放 1 个）

**事件**

- `PiMenuOpenEvent`（可取消；菜单物品触发时 `source=item`）。

**实现状态（2026-12-20）**

- 已实现：`menus.yml` 全局配置、`menus/<id>.yml` 菜单文件、默认 `main.yml` 生成；物品/标题/lore 占位符；动作 `command` / `console` / `message` / `open_menu` / `close` / `sound`；条件 `permission` / `placeholder`；点击冷却；`PiMenuOpenEvent`；`/pi menu reload`。
- 2026-12-20 新增菜单物品媒介：`menu_item` 配置（默认指南针、右键空气/方块/实体打开 `main`）、`custom_data.pi_menu_item` 标记识别、`/menu item` 防重复获取；`/pi reload` 热重载配置。已由服务端验证配置解析与命令，客户端右键打开待玩家实测。
- 登录/登出清理：玩家登出时移除点击冷却/快速右键记录；菜单默认值统一由 `MenuTriggerSettings.from(...)` 提供。
- 已实测：菜单加载/reload、默认文件生成、控制台玩家校验；GUI 点击与动作因无客户端未实测。
- 权限现状：菜单 permission 与条件 permission 在无 LuckPerms 时按 OP 处理。
- v1 未实现：物品 `give` 动作、菜单内翻页/动态列表、GUI 级物品移动（当前锁定）。

**依赖 / 待机**

- 软依赖 placeholders / economy；缺失时相关占位符为空、经济条件不满足。

**验收**

1. 菜单可打开、关闭，权限生效。
2. 动作按配置执行；命令动作带占位符解析。
3. 条件不满足时物品显示为禁用态（灰化 / 提示）。
4. 点击冷却生效，防连点。
5. 菜单文件热重载后新打开生效。
6. 非法 slot / size 报配置错误，不崩溃。

## 4. chat（聊天格式与审核）

**范围**

- 格式：前缀 / 后缀 / 昵称 / 消息，占位符解析。
- 审核：禁言 / 解禁、私聊、回复、昵称。
- 检测 TAB 时关闭格式功能，审核功能保留。

**非目标**

- v1 不做频道系统（全局 / 本地）、跨服聊天。
- 不做脏话过滤（后续）。

**配置 `chat.yml`**

```yaml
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
```

前缀 / 后缀 / 称号由 `permissions.yml` 提供（见 [core-services.md](core-services.md) 与 [integrations.md](integrations.md)）：

```yaml
provider: auto              # auto | luckperms | vanilla
fallback_builtin: true
groups:
  op:
    priority: 100
    op_level: 2
    permission: ""
    prefix: "&c[OP] "       # 末尾颜色延续到玩家名：OP 红名
    suffix: ""
  player:
    priority: 0
    op_level: 0
    permission: ""
    prefix: "&a"            # 普通玩家绿名
    suffix: ""
```

**命令**

- 玩家：`/msg`（原版命令，chat 只做禁言拦截与 reply 追踪）、`/reply`、`/nick`
- 管理：`/pi chat mute <player> [duration] [reason]`、`/pi chat unmute <player>`

**数据**

- `pi_chat_mutes`、`pi_chat_nicknames`。

**事件**

- `PiChatFormatEvent`（可取消；可改 format / prefix / suffix / nickname）。

**依赖 / 待机**

- 软依赖 placeholders、permissions。
- TAB 存在：`format=off`，模块仍 `ACTIVE`，`/pi status` 显示降级原因。

**实现状态（2026-12-05 v1）**

- 已实现：公共聊天格式（`%prefix%` / `%suffix%` / `%nickname%` / `%message%` + placeholders）、`PiChatFormatEvent`、昵称 `/nick`（持久化，支持清除）、禁言 `/pi chat mute|unmute`（持久化、默认时长、永久、过期清理）、`/reply` + 原版 `/msg` 回复追踪、进服/退服消息、TAB 存在时 `format=off`。
- 2026-12-21：格式开启时取消 `ServerChatEvent` 并广播完整格式化行（系统消息），避免原版聊天类型再加 `<玩家名>` 冗余前缀；服务端日志仍记录 `<name> message`。
- 禁言同时作用于公共聊天、`/me` 与 `/msg` / `/tell` / `/w`（通过 `CommandEvent` 拦截）；`/msg` 本身保持原版，不重复注册。
- 前缀/后缀通过 `PermissionService` 读取；2026-12-21 起由 `permissions.yml` 内置显示组（OP 红名/普通绿名/称号）或 LuckPerms 提供，缺失 LuckPerms 时内置组仍生效。
- 2026-12-20：昵称 / 禁言写回改为 `AsyncWrites` 异步落盘（内存先记、失败重试 3 次并记 ERROR）；登出清理回状态。
- 已由服务端 / RCON 验证：`/pi chat mute|unmute`、默认时长、永久、过期清理、重启后禁言保留、模块热启停、原版 `/msg` 未被覆盖、`chat.yml` 生成。
- 待客户端冒烟：聊天格式与颜色、昵称显示、欢迎/退服消息、禁言玩家被拦截、`/reply` 互通、`%pi:economy_balance%` 等占位符注入。

**验收**

1. 格式中的前缀 / 后缀 / 昵称 / 占位符正确解析。
2. 被禁言玩家发送消息被拦截并提示剩余时间。
3. 私聊 / 回复可用；离线目标提示；禁言对 `/msg` 同样生效。
4. 昵称长度与字符校验生效。
5. TAB 存在时不再重复格式化，禁言仍生效。

## 5. economy（经济与商店）

**范围**

- 账户、余额、转账、管理员发放 / 扣除 / 设置、排行榜。
- 内置虚拟经济；外部经济（LC / Impactor）适配模式。
- GUI 商店：配置商品、买价 / 卖价、库存（v1 无限）。
- 交易流水。

**非目标**

- v1 不做箱子商店、拍卖行、税收。
- 不做多货币。

**配置 `economy.yml`**

```yaml
provider: auto            # auto | virtual | lightmans | impactor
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
```

`shop.yml`（价格均为最小单位；`decimals=2` 时 `100` 表示 1.00）：

```yaml
title: "服务器商店"
size: 27
items:
  apple:
    slot: 10
    material: minecraft:apple
    amount: 1
    buy: 10
    sell: 5
```

**命令**

- 玩家：`/balance`、`/pay <player> <amount>`、`/baltop`、`/shop`
- 管理：`/pi economy balance|give|take|set|pay ...`、`/pi economy shop reload`

**数据**

- `pi_economy_accounts`、`pi_economy_transactions`。

**事件**

- `PiEconomyPreTransactionEvent`（可取消）。
- `PiEconomyPostTransactionEvent`。

**依赖 / 待机**

- 软依赖 placeholders。
- 外部经济存在：适配模式，模块 `ACTIVE`，`providerId` 指向外部，内置账户不记账。
- 外部提供者不支持转账：`/pay` 返回不支持提示。

**实现状态（2026-12-05 v1）**

- 已实现：虚拟经济账户 / 余额 / 存取 / 转账 / 排行榜、玩家首次上线初始余额、乐观锁 + 单事务记账、`PiEconomyPreTransactionEvent` / `PiEconomyPostTransactionEvent`、`/balance` `/pay` `/baltop` `/shop`、`/pi economy balance|give|take|set|pay`、`/pi economy shop reload`、GUI 商店（左键买入 / 右键卖出、v1 无限库存、背包满退款）、`pi_economy_transactions` 流水与 audit 镜像。
- 金额全链路使用最小单位 `BIGINT`；命令输入按 `decimals` 换算（`decimals=2` 时输入 `100` 为 1.00）。
- 外部经济：LC / Impactor 适配器**尚未实现**；`auto` 下检测到外部经济时 economy 进入 `STANDBY`（避免双记账），显式 `provider: virtual` 仍使用内置实现。
- 已由服务端 / RCON 验证：give / take / set / pay、余额不足、自转账拒绝、baltop、流水、审计镜像、模块热启停与数据持久化。
- v1 每次变更在服务器线程同步等待 SQLite 事务（单事务 + 乐观锁重试 ≤3 次）；后续可改为内存缓存 + 异步写回以降低 TPS 抖动。
- 2026-12-20：`ensureAccount` / `updateName` 改异步落盘；交易与余额/排行查询仍同步等待事务结果（正确性边界）。
- 待客户端冒烟：商店 GUI 买卖与背包满退款、玩家上线初始余额、`%pi:economy_balance%` 占位符（需在线玩家）。

**验收**

1. 转账原子，无双花；余额与流水一致。
2. 余额不足 / 账户缺失返回明确结果。
3. 管理员操作有独立权限与审计记录。
4. 商店买入 / 卖出正确扣款 / 入账，背包满时拒绝。
5. 外部经济模式下不写内置账户表。
6. `baltop` 分页、排序正确。

## 6. claims（领地与区域 flags）

**范围**

- 区块领地：创建 / 删除 / 列表 / 信任 / flags。
- flags：`build`、`break`、`interact`、`pvp`、`explosion`、`mob_griefing`、`entry`、`item_pickup`。
- 自有圈地 + 外部圈地（OPAC / FTB Chunks）只读适配。

**非目标**

- v1 不做子区块、租赁、城镇系统。
- 不做跨服同步。

**配置 `claims.yml`**

```yaml
provider: auto            # auto | internal | opac | ftb-chunks
max_claims: 9
claim_cost: 0            # 最小单位；decimals=2 时 100 = 1.00
flags:
  build: allow
  break: allow
  interact: allow
  pvp: deny
  explosion: deny
  mob_griefing: deny
  entry: allow
  item_pickup: allow
```

**命令**

- 玩家：`/claim`、`/unclaim`、`/claim list`、`/claim trust <player>`、`/claim untrust <player>`、`/claim flag <flag> <value>`
- 管理：`/pi claims list [player]`、`/pi claims unclaim <player> <world> <chunkX> <chunkZ>`、`/pi claims flag <player> <world> <chunkX> <chunkZ> <flag> <value>`（world 为维度资源 id，如 `minecraft:overworld`）

**数据**

- `pi_claims_claims`、`pi_claims_trust`；flags 以 JSON 存储。

**事件**

- `PiClaimActionEvent`（可取消）。

**依赖 / 待机**

- 软依赖 economy（领地费用，`claim_cost` 为最小单位）。
- 外部圈地（OPAC / FTB Chunks）：**v1 适配器未实现**；`auto` 下检测到外部圈地时 claims 进入 `STANDBY`（避免双重保护），显式 `provider: internal` 仍使用内部圈地。

**实现状态（2026-12-05 v1）**

- 已实现：内部区块领地（创建/删除/列表/信任/flag）、`pi_claims_claims` + `pi_claims_trust`、按 owner 上限与可选圈地费用、`PiClaimActionEvent`、`pi:claims_count` 占位符、`/pi tools top claim` 排行榜、`/pi reload` 热重载。
- 已强制执行 flags：`build`、`break`、`interact`、`pvp`、`explosion`。`mob_griefing`、`entry`、`item_pickup` v1 可配置并持久化，但尚未接入事件拦截。
- 爆炸保护按“移除受保护方块”实现；owner 自己的 TNT 也受 `explosion: deny` 限制（v1 未区分来源）。
- 圈地费用在创建时扣除，取消领地不退款；`claim_cost: 0` 时不需要 economy。
- 2026-12-20：领地写入（创建显式 id、删除、信任、flag）改为 `AsyncWrites` 异步落盘，内存为运行时权威；排行榜 `top` 改为内存计数，不再同步查库。
- 已由服务端 / RCON 验证：模块 ACTIVE、`claims.yml` 生成、占位符 10 键、`/pi claims list|flag|unclaim`、`/pi tools top claim`、数据加载与删除。
- 待客户端冒烟：玩家 `/claim`/`/unclaim`/trust/flag、非信任玩家破坏/放置/交互/PvP/爆炸拦截、费用扣除。

**验收**

1. 创建 / 删除领地正确，边界判断准确。
2. 非信任玩家受 flags 限制；信任玩家可建造。
3. flags 修改即时生效。
4. 外部圈地 v1 进入 STANDBY（OPAC / FTB Chunks 适配器待办）。
5. 领地数量上限、费用（若配置）生效。

## 7. tools（管理工具）

**范围**

- MOTD、维护模式、查看背包、查看末影箱、礼包、排行榜。
- 每个子功能独立开关。

**非目标**

- v1 不做全息字、NPC、伪装。
- 不做跨服排行榜。

**配置 `tools.yml`**

```yaml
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
      permission: ""      # 留空 = 所有玩家；填节点需权限提供者（LuckPerms）生效
      auto_give: true     # 首次进服自动发放一次（一次性）
      cooldown: 24h       # auto_give=true 时忽略
      items:
        - "pi:menu_item 1"      # menus 菜单物品（当前配置的媒介）
        - "minecraft:stone_sword 1"
        - "minecraft:bread 16"
leaderboards:
  enabled: true
  page_size: 10
```

**命令**

- 玩家：`/kit <name>`（按 `kits.definitions.<name>.permission` 与冷却；`auto_give=true` 的礼包为一次性，已领取后拒绝）
- 管理：`/pi tools motd`、`/pi tools motd set "<line1>" ["<line2>"]`
- 管理：`/pi tools maintenance <on|off>`
- 管理：`/pi tools invsee <player>`、`/pi tools enderchest <player>`
- 管理：`/pi tools kit give <kit> [player]`、`/pi tools kit list`
- 管理：`/pi tools top <economy|claim> [page]`

**数据**

- `pi_tools_kit_cooldowns`（礼包冷却持久化）、`pi_tools_kit_auto_claims`（一次性自动礼包领取记录）。
- 礼包物品支持特殊 id `pi:menu_item`：发放时由 menus 模块按当前 `menu_item` 配置生成菜单物品；menus 不可用或菜单物品禁用时跳过该项。

**依赖 / 待机**

- 软依赖 placeholders / economy；缺失时相关子功能禁用。

**实现状态（2026-12-05 v1）**

- 已实现：MOTD（双行、热更新、写回 `tools.yml`、重启生效）、维护模式（登录踢出非 OP/`pi.tools.maintenance.bypass`、状态落盘）、`invsee`（默认只读，可配 editable）、`enderchest`（默认只读）、礼包（`/kit` + 冷却持久化 + 管理员 give/list）、经济排行榜。
- MOTD 通过运行时 `MinecraftServer.setMotd` + `invalidateStatus` 生效，不写 `server.properties`。
- 背包/末影箱 GUI 默认只读；`editable=true` 时允许直接修改目标在线玩家的对应容器（v1 仅在线目标）。
- 已由服务端 / RCON / Server List Ping 验证：MOTD 默认/热更新/重启后保持、维护开关与重启保持、`kit list`、经济 top、`tools.yml` 写回、`pi_tools_kit_cooldowns` 建表。
- 2026-12-20 新增礼包 `auto_give`（首次进服自动发放一次并落 `pi_tools_kit_auto_claims`，之后 `/kit` 拒绝）与 `pi:menu_item` 特殊物品（默认新手礼包 `starter` 含 1 个菜单指南针）；实现与编译通过，待服务端/客户端实测。
- 礼包一次性领取记录与冷却写入改为异步落盘（内存先记、后台提交，失败重试 3 次并记 ERROR；登录/命令主线程不再等待 SQLite）；启动加载与表初始化仍在启用阶段同步完成。- 待客户端冒烟：维护模式登录踢出、invsee/enderchest GUI（只读与 editable）、`/kit` 领取与冷却、背包满掉落。
- `/pi tools top claim` 已接入 claims 排行榜（top + 名称解析）。

**验收**

1. MOTD 修改后下一次服务器列表刷新生效。
2. 维护模式踢出非白名单玩家，提示正确。
3. invsee / enderchest 只读（默认）且不复制物品。
4. 礼包权限、冷却、物品发放正确。
5. 排行榜分页正确，空数据不报错。

## 8. auth（登录认证）

**范围**

- 离线服注册 / 登录 / 登出 / 改密。
- 会话保持（UUID + IP + 过期时间）。
- 限流、锁定、失败计数。
- 登录前限制（移动 / 聊天 / 命令 / 失明，可配置）。

**非目标**

- 不做正版验证绕过；在线模式自动待机。
- v1 不做邮箱找回、2FA（字段预留）。

**配置 `auth.yml`**

```yaml
session:
  duration: 12h
  bind_ip: true
security:
  hash: argon2id
  min_password_length: 8
  max_attempts: 5
  lockout: 5m
  rate_limit: 5/m
restrictions:
  freeze: true
  block_chat: true
  block_commands: true
  blindness: true
```

**命令**

- 玩家：`/register <password> <password>`、`/login <password>`、`/logout`、`/changepassword <old> <new>`
- 管理：`/pi auth unlock <player>`

**数据**

- `pi_auth_accounts`、`pi_auth_sessions`。

**事件**

- `PiAuthLoginEvent`（成功 / 失败）。

**依赖 / 待机**

- 在线模式（`online-mode=true`）：`STANDBY`，原因 `online-mode=true`。
- 离线模式：`ACTIVE`。

**验收**

1. 在线模式自动待机，不影响正版玩家。
2. 注册 / 登录 / 登出 / 改密流程正确。
3. 密码只存 Argon2id 哈希，日志无密码。
4. 连续失败锁定，限流生效。
5. 会话在有效期内免登录；IP 绑定可配置。
6. 登录前限制按配置生效。

## 9. rpg（技能 / 职业，后续）

- 不在 v1 范围；默认 `off`。
- 预留：技能树、职业、经验、被动效果。
- 契约在进入开发前单独补充。

## 10. worlds（多世界 + 每世界规则，规划）

- 默认完全原版；没有配置/覆盖时不改变任何行为。
- 多世界生命周期：runtime-first，预注册池只做最小兜底（默认 0 或 1 槽）。
- 每世界 GameRules：附加 RuleSet，覆盖优先；未覆盖规则跟随全局；删除全部覆盖后回到原版共享实例。
- 时间/天气：默认 inherit；可选 fixed，仅对目标维度生效。
- 不在 v1：运行时新增维度类型、自定义生成器、传送门、跨服。
- 完整契约见 [worlds.md](worlds.md)。
- **实现状态**：规则层 v1 已实现（mixin 覆盖、20 tick 传播、`/pi worlds rules`、持久化、热重载）；多世界生命周期暂停，runtime 构造触发 chunk/POI 死锁，待池/现成模组 spike。