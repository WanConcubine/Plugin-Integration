# 命令与权限契约

- 版本：v0.1
- 命令根：`/pi`
- 状态：Draft

## 1. 命令树

```
/pi
├── status
├── version
├── reload
├── modules
│   ├── list
│   ├── info <id>
│   └── set <id> <on|auto|off>
├── audit
│   ├── lookup [--player <name>] [--action <type>] [--time <duration>] [--radius <n>] [--page <n>]
│   ├── rollback <record-id|session> [confirm [force]]
│   │   └── batch <filter> [confirm [--force]]
│   └── purge [<duration>] [confirm]
├── placeholders
│   ├── list
│   └── parse <template> [player]
├── menu
│   ├── open <menu-id> [player]
│   └── reload
├── chat
│   ├── mute <player> [duration] [reason]
│   └── unmute <player>
├── economy
│   ├── balance [player]
│   ├── give <player> <amount>
│   ├── take <player> <amount>
│   ├── set <player> <amount>
│   ├── pay <player> <amount>
│   └── shop
│       └── reload
├── claims
│   ├── list [player]
│   ├── unclaim <player> <world> <chunkX> <chunkZ>
│   └── flag <player> <world> <chunkX> <chunkZ> <flag> <value>
├── tools
│   ├── motd [set <text>]
│   ├── maintenance <on|off>
│   ├── invsee <player>
│   ├── enderchest <player>
│   ├── kit <give|list> ...
│   └── top <economy|claim> [page]
├── worlds
│   ├── list
│   ├── info <name>
│   ├── create <name> <dimensionType> [generator] [seed]
│   ├── delete <name> confirm
│   ├── load <name>
│   ├── unload <name>
│   ├── tp <player> <name>
│   ├── rules <world> list|set <rule> <value>|reset [rule]
│   ├── time <world> inherit|fixed <ticks>
│   ├── weather <world> inherit|clear|rain|thunder
│   └── reload
└── auth
    └── unlock <player>
```

玩家侧别名（可配置关闭）：

```
/menu <id>
/balance  /pay <player> <amount>  /baltop  /shop
/kit <name>
/claim  /unclaim  /claim list  /claim trust <player>  /claim flag <flag> <value>
/world list  /world tp <name>  /world info [name]
/msg <player> <text>  /reply <text>  /nick <name>
/login <password>  /register <password> <password>  /logout  /changepassword <old> <new>
```

- `/msg` 使用原版命令（不重复注册）；chat 模块通过命令事件执行禁言拦截并追踪 `/reply` 目标。
- `/reply`、`/nick` 由 chat 模块注册。

## 2. 权限节点

| 节点 | 默认 | 说明 |
|---|---|---|
| `pi.admin` | OP | 管理总入口（`/pi status`、`/pi version`、`/pi modules`、`/pi reload`） |
| `pi.module.<id>.manage` | OP | 单个模块开关 |
| `pi.audit.lookup` | OP | 审计查询 |
| `pi.audit.rollback` | OP | 审计回滚 |
| `pi.audit.purge` | OP | 审计清理 |
| `pi.placeholders.parse` | OP | 占位符调试 |
| `pi.menu.open.<id>` | 按菜单配置 | 打开指定菜单 |
| `pi.menu.admin` | OP | 代开菜单 |
| `pi.economy.admin` | OP | give / take / set |
| `pi.economy.pay` | true | 玩家转账 |
| `pi.economy.balance` | true | 查询余额 |
| `pi.claims.admin` | OP | 管理他人领地 |
| `pi.claims.claim` | true | 创建领地 |
| `pi.claims.trust` | true | 信任玩家 |
| `pi.claims.flag` | true | 修改自己领地的 flags |
| `pi.tools.motd` | OP | MOTD |
| `pi.tools.maintenance` | OP | 维护模式 |
| `pi.tools.invsee` | OP | 查看背包 |
| `pi.tools.enderchest` | OP | 查看末影箱 |
| `pi.tools.kit.admin` | OP | 管理礼包 |
| `pi.auth.admin` | OP | 解锁账号 |
| `pi.chat.mute` | OP | 禁言 |
| `pi.chat.nick` | true | 改昵称 |
| `pi.worlds.teleport` | true | `/world list|tp|info` |
| `pi.worlds.manage` | OP | 多世界创建/删除/加载/规则/时间/天气 |

- 默认值 `OP` 指 NeoForge 权限处理的 OP 等级 2+；`true` 指所有玩家。
- 接 LuckPerms 时以 LuckPerms 为准；无提供者时回退 OP/默认。
- 未知节点一律拒绝。

## 3. 参数格式

| 类型 | 格式 | 示例 |
|---|---|---|
| duration | `<n><s|m|h|d>`，可组合 | `30m`、`2h`、`7d` |
| amount | 正整数（最小单位由经济模块换算） | `100`、`1.5`（按 decimals 解析） |
| radius | 正整数（方块） | `64` |
| page | 正整数，从 1 开始 | `2` |
| world | 维度 id | `minecraft:overworld` |
| chunk | 整数 | `12`、`-3` |
| flag | 见模块契约 | `build` |

## 4. 输出与返回

- 成功：`return 1`（Brigadier 惯例），输出简洁结果。
- 失败：`return 0`，输出可读原因；不得只打日志。
- 所有面向玩家的文本走语言文件（`zh_cn` / `en_us`）。
- 分页输出：每页默认 10 条，最多 50 条；页尾给出翻页提示。
- 危险操作（回滚、清理、维护模式）必须二次确认或 `--confirm`。

## 5. 别名与冲突

- 默认注册模块别名；`commands.aliases: false` 可全部关闭，只保留 `/pi`。
- 注册前检测命令名是否已被占用：
  - 已占用且 `allow_conflicts: false`：跳过并 WARN。
  - 已占用且 `allow_conflicts: true`：仍跳过的优先级更高（不覆盖他人命令），但可通过 `/pi` 使用完整路径。
- 已知冲突对象：FTB Essentials（home / warp / tpa / back / rtp / spawn）、EssentialsX 类习惯、其他管理模组。
- 冲突解决建议写入启动日志与 `/pi status`。

## 6. Tab 补全

- 模块命令必须提供补全：
  - 模块 id、菜单 id、玩家名、维度、flag、页码。
- 补全不得触发阻塞 I/O；玩家名来自在线列表。
- 权限不足的选项不显示。

## 7. 命令状态拦截

- 命令常驻注册；执行时检查模块状态：
  - `DISABLED`：`module disabled: <id>`
  - `STANDBY`：`module standby: <id> (<reason>)`
  - `FAILED`：`module failed: <id> (see logs)`
  - `ACTIVE + degraded`：不拦截；相关子功能自行提示（如 `format=off`）。
- 拦截发生在参数解析之后、业务执行之前；仍要求权限检查。

## 8. 验收

1. `/pi status` 能显示全部模块、模式、状态、原因。
2. `/pi modules set` 写回配置并立即生效（可热应用项）。
3. 逐模块禁用后，其命令返回明确原因而非报错。
4. 别名冲突时不覆盖其他模组命令，有 WARN。
5. 危险操作有确认与独立权限。
6. 所有输出走语言文件，中英文可切换。
7. Tab 补全不阻塞、不泄露无权限选项。