# commands 模块契约

- 版本：v0.1 草案
- 模块 id：`commands`
- 状态：P0，v1 已实现
- 优先级：P0（排在 placeholders 之后）
- 对标：EssentialsX 核心命令子集
- 关联：[EssentialsX 覆盖矩阵](essentialsx-coverage-matrix.md)、[模块 SPI](module-spi.md)、[core 服务](core-services.md)、[命令与权限](commands-permissions.md)

## 1. 定位

`commands` 只做 EssentialsX 的「日常命令层」，不吞并经济、聊天、保护、礼包。

原则：

1. **原版优先**：1.21.1 已有的命令不注册、不覆盖。
2. **现有模块优先**：经济归 economy、聊天归 chat、保护归 claims、礼包/查看背包归 tools。
3. **只覆盖非原版、跨模块的玩家命令**：家、传送点、传送请求、返回、随机传送、信息、轻量实用工具。
4. **目标 32–34 条命令**，覆盖日常使用面，不追 160 条全量。

## 2. 范围

### v1 实现

- 家：`/sethome` `/home` `/delhome` `/listhomes`
- 传送点：`/warp` `/warps` `/setwarp` `/delwarp`
- 出生点：`/spawn`
- 传送请求：`/tpa` `/tpahere` `/tpaccept` `/tpdeny` `/tptoggle`
- 返回：`/back`
- 随机传送：`/rtp`
- 顶部/跳跃：`/top` `/jump`
- 信息：`/whois` `/seen` `/afk` `/ping`
- 实用工具：`/trash` `/hat` `/more` `/repair` `/workbench`
- 管理员传送：`/tppos <x> <y> <z> [yaw] [pitch] [world]`、`/tphere <player>`
- 轻量管理：`/fly` `/god` `/heal` `/feed` `/speed`

### 后续

- `/tempban`、`/jail`、`/unjail`、`/vanish`、`/sudo`
- `/near`、`/depth`
- `/skull`、`/light`
- `/tpall`
- 家的经济费用、传送费用

### 不做

- 原版已有命令：`/tp`、`/gamemode`、`/kick`、`/ban`、`/pardon`、`/give`、`/clear`、`/time`、`/weather`、`/list`、`/msg`、`/me` 等（`/tp` 到实体可跨维度；坐标跨维度用 `/execute in`；commands 不重复注册 `/tp`）
- 经济：economy
- 聊天/昵称/禁言：chat
- 圈地/保护：claims
- 礼包/末影箱/查看背包：tools
- 告示牌、GeoIP、Discord、XMPP、PowerTool、KittyCannon

## 3. 命令与权限

权限默认：

- `true`：所有玩家
- `op`：OP 等级 2+
- `admin`：`pi.admin` 或 OP

| 命令 | 权限 | 默认 | 说明 |
|---|---|---|---|
| `/sethome [name]` | `pi.commands.home.set` | true | 默认名 `home`；受家数量上限 |
| `/home [name]` | `pi.commands.home` | true | 传送家 |
| `/delhome <name>` | `pi.commands.home.del` | true | 删除自己的家 |
| `/listhomes [player]` | `pi.commands.home.list` | true | 查看他人需 `pi.commands.home.list.others` |
| `/warp <name>` | `pi.commands.warp` | true | 可选 `pi.commands.warp.<name>` |
| `/warps` | `pi.commands.warp.list` | true | 列出可用传送点 |
| `/setwarp <name>` | `pi.commands.warp.set` | op | 创建/覆盖传送点 |
| `/delwarp <name>` | `pi.commands.warp.del` | op | 删除传送点 |
| `/spawn` | `pi.commands.spawn` | true | 世界出生点 |
| `/tpa <player>` | `pi.commands.tpa` | true | 请求传送到对方 |
| `/tpahere <player>` | `pi.commands.tpahere` | true | 请求对方传送到自己 |
| `/tpaccept [player]` | `pi.commands.tpa.accept` | true | 接受请求 |
| `/tpdeny [player]` | `pi.commands.tpa.deny` | true | 拒绝请求 |
| `/tptoggle` | `pi.commands.tpa.toggle` | true | 拒绝所有请求 |
| `/back` | `pi.commands.back` | true | 死亡/传送前位置 |
| `/rtp` | `pi.commands.rtp` | true | 当前世界随机安全点 |
| `/top` | `pi.commands.top` | true | 传送到最高安全点 |
| `/jump` | `pi.commands.jump` | true | 向上找到可站立点 |
| `/whois <player>` | `pi.commands.whois` | true | 在线玩家信息 |
| `/seen <player>` | `pi.commands.seen` | true | 最近上下线 |
| `/afk [message]` | `pi.commands.afk` | true | 暂离状态 |
| `/ping [player]` | `pi.commands.ping` | true | 延迟 |
| `/trash` | `pi.commands.trash` | true | 打开垃圾桶容器 |
| `/hat` | `pi.commands.hat` | true | 主手换到头盔槽 |
| `/more` | `pi.commands.more` | true | 主手堆叠补满 |
| `/repair [hand\|all]` | `pi.commands.repair` | true | 修复耐久 |
| `/workbench` | `pi.commands.workbench` | true | 打开合成界面 |
| `/tppos <x> <y> <z> [yaw] [pitch] [world]` | `pi.commands.tppos` | op | 坐标传送；可指定维度 |
| `/tphere <player>` | `pi.commands.tphere` | op | 把目标传到执行者位置，可跨世界 |
| `/fly [player]` | `pi.commands.fly` | op | 他人需 `pi.commands.fly.others` |
| `/god [player]` | `pi.commands.god` | op | 免伤 |
| `/heal [player]` | `pi.commands.heal` | op | 回血 |
| `/feed [player]` | `pi.commands.feed` | op | 饱食 |
| `/speed <walk\|fly> <0-10> [player]` | `pi.commands.speed` | op | 速度 |

额外权限：

- `pi.commands.home.limit.<n>`：家数量上限，取最高值；默认 3。
- `pi.commands.bypass.warmup`：跳过传送蓄力。
- `pi.commands.bypass.cooldown`：跳过冷却。
- `pi.commands.warp.<name>`：限制单个传送点可见/可用（可选）。
- `pi.commands.admin`：管理类命令总入口。

## 4. 配置 `commands.yml`

```yaml
homes:
  enabled: true
  default_limit: 3
  default_name: home
  warmup: 3s
  cooldown: 30s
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
  # auto: 注册非冲突别名，冲突跳过并标记降级
  # force: 尝试全部注册（需要核心 commands.allow_conflicts=true，不推荐）
  mode: auto
```

v1 不引入经济费用；后续可加 `costs` 段。

## 5. 数据

通过 core `Storage` 使用 SQLite（MySQL 不在 v1）：

```sql
CREATE TABLE pi_commands_homes (
    player_uuid TEXT NOT NULL,
    name        TEXT NOT NULL,
    world       TEXT NOT NULL,
    x REAL NOT NULL,
    y REAL NOT NULL,
    z REAL NOT NULL,
    yaw REAL NOT NULL,
    pitch REAL NOT NULL,
    created_at  BIGINT NOT NULL,
    PRIMARY KEY (player_uuid, name)
);

CREATE TABLE pi_commands_warps (
    name        TEXT PRIMARY KEY,
    world       TEXT NOT NULL,
    x REAL NOT NULL,
    y REAL NOT NULL,
    z REAL NOT NULL,
    yaw REAL NOT NULL,
    pitch REAL NOT NULL,
    permission  TEXT,
    created_by  TEXT,
    created_at  BIGINT NOT NULL
);

CREATE TABLE pi_commands_back (
    player_uuid TEXT PRIMARY KEY,
    world       TEXT NOT NULL,
    x REAL NOT NULL,
    y REAL NOT NULL,
    z REAL NOT NULL,
    yaw REAL NOT NULL,
    pitch REAL NOT NULL,
    kind        TEXT NOT NULL,   -- death | teleport
    updated_at  BIGINT NOT NULL
);

CREATE TABLE pi_commands_seen (
    player_uuid TEXT PRIMARY KEY,
    last_login  BIGINT,
    last_logout BIGINT,
    last_seen   BIGINT
);
```

- TPA 请求只保存在内存，带超时。
- 家/传送点/back/seen 异步读写；玩家数据按需缓存。
- 禁用模块不删除数据。
- 家数量在写入前校验权限上限。

## 6. 传送语义

- 蓄力（warmup）：移动超过 0.5 格或受伤取消；`bypass.warmup` 可跳过。
- 冷却（cooldown）：命令级冷却；`bypass.cooldown` 可跳过。
- 跨世界：`homes.cross_world` / `warps.cross_world` / `tpa.cross_world` 控制；不允许时明确提示。
- 管理员 `/tppos` / `/tphere`：按参数/目标跨世界，不受玩家侧 `cross_world` 配置限制；原版 `/tp` 到实体也可跨维度，坐标跨维度用 `/execute in`。
- TPA：同一玩家只保留一个待处理请求；超时自动失效；`tptoggle` 后拒绝所有请求。
- Back：记录传送/死亡前位置；`/back` 本身不再写入 back，避免循环；失败传送不覆盖记录。
- RTP：安全落点（下方实体方块、上方两格空气、非液体、在世界边界内）；最多 `attempts` 次；失败提示。
- Top/Jump：只落到安全位置；越界/无安全点提示。
- Spawn：使用世界出生点；设置出生点使用原版 `/setworldspawn`。

## 7. 生命周期与降级

- `onRegister`：注册命令、加载配置。
- `onEnable`：初始化数据、注册登录/登出/死亡/伤害监听；启动缓存。
- `onDisable`：取消任务、清理 TPA 请求、刷新数据。
- 无硬依赖；软依赖 placeholders（消息）。
- **FTB Essentials 同时存在**：
  - `aliases.mode=auto`：逐个命令检测冲突，冲突别名跳过；模块保持 `ACTIVE`，`degraded=true`，原因 `alias conflicts: ftbessentials`。
  - `aliases.mode=force`：尝试全部注册；需要核心 `commands.allow_conflicts=true`；不推荐，可能覆盖/冲突。
  - 不依赖 FTB Essentials，不打包其代码。
- 原版命令不注册、不覆盖；`/list`、`/tp`、`/gamemode`、`/ban` 等继续由原版提供。

## 8. 验收

1. 家、传送点、back、seen 重启后保留。
2. 家数量上限按 `pi.commands.home.limit.<n>` 取最高值。
3. 蓄力/冷却生效；移动/受伤取消蓄力；bypass 权限生效。
4. TPA 接受/拒绝/超时/tptoggle 正确；跨世界规则生效。
5. `/back` 在死亡/传送后可用，不产生循环。
6. `/rtp` 落在安全方块，遵守世界边界。
7. `/top` `/jump` 不把玩家放进方块或虚空。
8. 信息与实用工具命令在权限范围内工作。
9. `/fly` `/god` `/heal` `/feed` `/speed` 支持他人目标时权限正确。
10. `/tppos` 指定 world 与 `/tphere` 目标在另一维度时可正确传送。
11. FTB Essentials 存在时冲突别名被跳过，模块显示降级原因，非冲突命令可用。
12. 模块 `off` 后命令返回不可用，数据保留。
13. 不重复注册原版命令。

## 9. 实现状态（2026-12-05）

- 已实现 v1 34 条命令：家、传送点、出生点、tpa、back、rtp、top/jump、whois/seen/afk/ping、trash/hat/more/repair/workbench、tppos/tphere、fly/god/heal/feed/speed。
- 数据：SQLite `pi_commands_homes` / `warps` / `back` / `seen`；首次启动生成 `commands.yml`。
- 已实测：模块加载、命令注册、控制台玩家校验、warps 从数据库加载、seen 查询、命令冲突跳过逻辑。
- 未实测（无客户端）：真实玩家的家/传送/TPA/back 流程、菜单打开、飞行/无敌/速度效果。
- FTB Essentials 存在时：核心注册器逐个跳过冲突别名；模块在环境检测中标记降级（`alias conflicts: ftbessentials`）。
- v1 排除：tempban、jail、vanish、sudo、mail、ignore、socialspy、near/depth、skull/light、tpall、经济费用、`/pi` 命名空间回退。
- v1 权限现状：玩家命令默认开放；管理命令按 OP；`home.limit.<n>` 与 `bypass.warmup/cooldown` 节点尚未接 LuckPerms，当前以默认值与 OP 处理。

## 10. 待确认

1. commands 模块优先级：P0（下一模块）还是 P1？
2. 是否在 v1 前移 `/tempban`、`/vanish`？
3. 是否引入经济费用（家、传送点、tpa、rtp）？
4. FTB Essentials 默认策略：跳过冲突别名（当前建议），还是整模块待机？
5. 是否需要 `/pi` 命名空间回退（如 `/pi home`）？当前 v1 不做。