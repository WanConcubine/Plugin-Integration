# worlds 模块契约（多世界 + 每世界规则）

- 版本：v0.1 草案
- 模块 id：`worlds`
- 状态：**规则层 v1 已实现**；多世界生命周期暂停（runtime 构造会触发 chunk/POI 死锁，待池/现成模组 spike）
- 优先级：P1（规则层优先交付）
- 对标：Multiverse-Core（Bukkit/Paper 多世界）、Multiworld 模组；原版 datapack 维度
- 关联：[模块 SPI](module-spi.md)、[模块行为契约](modules.md)、[事件](events.md)、[配置](config.md)、[命令与权限](commands-permissions.md)、[模块与对标映射](module-plugin-map.md)

## 1. 定位

`worlds` 负责两件事：

1. **多世界生命周期**：创建 / 删除 / 加载 / 卸载 / 传送 / 列表。
2. **每世界规则**：在默认完全原版的前提下，允许给任意维度附加独立 GameRules；独立规则优先级高于全局。

设计原则：

1. **默认原版**：没有配置、没有附加规则时，服务器行为与纯原版完全一致。
2. **runtime-first**：能在服务器运行期完成的动作，全部运行期做；预注册只用于客户端/注册表强制要求、无法 runtime 实现的兜底。
3. **最小预注册**：维度池默认 0 或 1 个空槽；池是实现细节，不是产品模型。
4. **开闭原则**：规则层通过“附加 RuleSet”扩展，不修改原版命令；没有附加时直接透传原版 GameRules。
5. **不重复原版命令**：`/gamerule`、`/time`、`/weather` 保持原版；per-world 操作走 `/pi worlds ...` 或 `/world ...`。

## 2. 技术事实（NeoForge 1.21.1）

- 所有 `ServerLevel.getGameRules()` 最终走 `Level.levelData.getGameRules()`。
- 主世界是 `PrimaryLevelData`；其他维度是 `DerivedLevelData`，其 `getGameRules()` 直接委托主世界 `WorldData`。
- 因此**原版 GameRules 是全服共享的一份实例**：`/gamerule keepInventory true` 对所有维度生效。这不是本模组行为，也不应改变。
- 维度来自 `LevelStem` 动态注册表，服务器启动后冻结；Bukkit/Paper 的多世界插件能热创建，是因为平台内部提供了世界 API 并处理客户端同步。
- NeoForge 没有官方运行时注册维度 API；客户端登录时同步的是维度类型等注册表，新增**维度类型**必须预注册，新增**维度 key** 是否要求客户端注册需 spike 验证。

## 3. 范围

### v1 目标

- 受管世界：`create` / `delete` / `load` / `unload` / `list` / `info` / `tp`。
- 任意已有维度（原版、模组、datapack、受管世界）可附加独立 GameRules，覆盖全局。
- 每世界时间 / 天气策略：默认继承原版；可选固定。
- runtime-first 后端；最小预注册池兜底。
- 配置、命令、事件、权限、热重载、持久化。

### 非目标（v1）

- 运行时新增**维度类型**（客户端同步不可控）。
- 自定义地形生成器、结构集、世界模板、预生成。
- 传送门、跨服同步、世界镜像。
- 每世界独立经济/聊天/权限体系。
- 删除原版维度或修改其存档；原版维度只能附加规则。
- 兼容其他多世界模组的完整数据迁移（仅检测与让位，见 §12）。

## 4. 术语

| 术语 | 含义 |
|---|---|
| 受管世界 | `worlds.yml` 中登记、由本模块创建/加载/删除的世界 |
| 维度 key | `ResourceKey<Level>`，如 `minecraft:overworld`、`pi:resource` |
| 维度类型 | `DimensionType`，决定天空、光照、坐标缩放等；客户端必须认识 |
| 规则覆盖 | 某个维度显式设置的 GameRules 值 |
| RuleSet | 绑定到维度的独立 GameRules 实例 + 覆盖表 |
| runtime 后端 | 运行期直接构造 `ServerLevel`，不写 `LevelStem` 注册表 |
| pool 后端 | 启动时预注册最小空维度，运行期分配/回收槽位 |

## 5. 架构

### 5.1 模块组成

- `WorldsModule`：生命周期、命令、配置、事件。
- `WorldBackend`：`RuntimeBackend` / `PoolBackend`，由 `backend: auto|runtime|pool` 选择。
- `WorldRuleService`：RuleSet 附加、覆盖、全局传播。
- `LevelGameRulesMixin`：在 `Level.getGameRules()` 返回附加 RuleSet；无附加时原样返回。

### 5.2 runtime 后端（首选）

- 不向冻结的 `LevelStem` 注册表写入条目。
- 用原版维度类型（`minecraft:overworld` / `the_nether` / `the_end` 或已注册类型）构造 `LevelStem` 与 `ServerLevel`。
- 每个受管世界使用独立存档目录：`<serverRoot>/pi_worlds/<name>/`，便于运行期创建/删除。
- 构造与注册使用内部 API/反射，集中隔离在 `RuntimeWorldAccess`；失败只影响 worlds 模块。
- 加载：构造 `ServerLevel` → 加入服务器 levels → 玩家可传送。
- 卸载：迁移玩家 → 保存 → 关闭 storage → 从 levels 移除。
- 客户端：依赖“未知维度 key + 已知维度类型”可接受；由 spike Gate A 验证。

### 5.3 pool 后端（兜底）

- 仅在 runtime 后端无法满足客户端同步时启用。
- 启动时通过模组内置 datapack 预注册**最小数量**空维度；spike 后默认 `pool.size: 0`（禁用）；runtime 回归失败时设为 1。
- 槽位维度 key 固定（如 `pi:pool_0`），玩家看到的是世界显示名。
- `create` 分配空槽、初始化世界数据；`delete` 清空槽位数据并归还。
- 槽位数量在打包时固定；修改池大小需重启。
- 池槽位与 runtime 世界可共存；`auto` 优先 runtime，runtime 失败时才分配池槽。

### 5.4 后端选择

- `auto`：尝试 runtime；spike/运行期失败 → 记录 WARN，若配置允许则回落 pool。
- `runtime`：强制 runtime；失败则 `create` 报错，不影响已有世界。
- `pool`：强制池。
- 已有受管世界时切换后端可能改变存储位置；v1 要求切换后端需先卸载并迁移/清空，默认禁止在线切换（需重启）。

## 6. 每世界规则层

### 6.1 附加语义

- 默认：`Level.getGameRules()` 返回原版共享实例，无任何行为变化。
- 某维度第一次设置覆盖时：
  - 创建独立 `GameRules`，以当前全局值为基线；
  - 应用覆盖值；
  - 绑定到该维度，`getGameRules()` 返回独立实例。
- 覆盖优先级：**维度覆盖 > 全局值 > 原版默认**。
- 删除该维度全部覆盖：
  - 解除绑定，重新返回全局共享实例；
  - 结果等价于原版。

### 6.2 全局传播（保持继承）

- 模块每 20 tick 采样全局 GameRules；发现值变化时，把变化同步到所有附加了 RuleSet 的维度中**未被覆盖**的规则。
- 不拦截原版 `/gamerule`；OP 仍可用原版命令修改全局。
- 被覆盖的规则不随全局变化，直到 `reset`。
- 传播只在差异存在时写入，不产生每 tick 全量写。

### 6.3 规则读写

- 规则名使用原版名称（如 `keepInventory`、`doDaylightCycle`）。
- 支持 boolean / integer 规则；未知名称或类型不匹配返回失败。
- 读取无附加维度时返回全局值。
- `/pi worlds rules <world> list` 显示：全局值、覆盖值、有效值。

### 6.4 时间与天气

- 默认 `inherit`：完全原版；`/time` 仍作用于所有维度，`/weather` 保持原版。
- `time.mode: fixed`：
  - 每 20 tick 将目标维度的 `dayTime` 固定为配置值；
  - 自动附加 `doDaylightCycle=false` 覆盖（除非显式覆盖该规则）；
  - 只影响目标维度。
- `weather.mode: fixed`（`clear|rain|thunder`）：
  - 每 20 tick 设置该维度天气；
  - 自动附加 `doWeatherCycle=false` 覆盖；
  - 只影响目标维度。
- 固定策略自动附加的规则标记为“隐式覆盖”：切换回 `inherit` 时自动移除；用户显式 set 的同名规则保留。
- 固定策略只对配置了的世界生效；未配置世界不产生额外调度。

## 7. 生命周期

### 7.1 创建

- 名称：`[a-z0-9_-]{1,32}`，全局唯一；显示名可另配。
- 维度 key：受管世界默认 `pi:<name>`；若与其他维度 key 冲突则创建失败。
- 必填：名称、维度类型、生成器（`noise|flat`）、种子。
- 可选：`load_on_start`、边界、出生点、规则覆盖、时间/天气策略。
- 创建成功后立即加载（默认）并可传送；失败回滚配置与目录。
- 不自动设置全局规则。

### 7.2 加载 / 卸载

- 加载：已注册但未加载的受管世界；或创建后首次加载。
- 卸载：
  - 先向该世界玩家发送 chat 提示（可配标题/音效）：`世界 <name> 正在卸载，已传送回 <fallback>`；
  - 再迁移该世界玩家到 `fallback_world`；
  - 保存关卡数据；
  - 从服务器 levels 移除并关闭 storage。
- 卸载/删除提示必须带世界显示名与目标世界，不能静默传送；提示模板可配置。
- 原版维度不可卸载/删除（受管世界除外）。

### 7.3 删除

- 必须已卸载或先自动卸载；
- 玩家在线时先发 chat 提示（`世界 <name> 即将删除，数据不可恢复；已传送回 <fallback>`），再迁移；
- 必须二次确认（命令带 `confirm`）；
- 删除存档目录与配置条目；不可恢复；
- 默认世界/原版维度拒绝删除；
- 删除前触发可取消事件。

### 7.4 传送与列表

- `/world list`：列出所有维度（受管、原版、模组）与加载状态；受管世界显示是否可删除。
- `/world tp <name>`：受管世界未加载时自动加载，再传送。
- `/pi worlds info <name>`：维度 key、类型、生成器、种子、加载状态、规则覆盖、时间/天气策略、存储位置。

## 8. 配置 `worlds.yml`

当前规则层配置（多世界配置字段暂未启用）：

```yaml
rules:
  minecraft:the_nether:
    keepInventory: "false"
  minecraft:the_end:
    doDaylightCycle: "false"
```

- `rules.<dimension>.<rule>` 是显式覆盖；缺省表示继承全局。
- 命令修改规则后写回本文件。
- 多世界生命周期的 `backend/pool/worlds` 配置为规划字段，当前不读取、不生效。

```yaml
# 规划（当前不启用）
backend: auto            # auto | runtime | pool
provider: internal
pool:
  size: 0
defaults:
  fallback_world: minecraft:overworld
  load_on_start: true
  notify:
    unload: "&e世界 %world% 正在卸载，已传送回 %fallback%"
    delete: "&c世界 %world% 即将删除，数据不可恢复；已传送回 %fallback%"
    title: false
    sound: ""
```

## 9. 命令与权限

### 玩家

- `/world list`、`/world tp <name>`、`/world info [name]`：**规划（多世界生命周期，当前未注册）**

### 规则层（当前已注册）

- `/pi worlds list`
- `/pi worlds info <dimension>`
- `/pi worlds rules <dimension> list`
- `/pi worlds rules <dimension> set <rule> <value>`
- `/pi worlds rules <dimension> reset [rule]`
- `/pi worlds reload`

### 多世界生命周期（规划，当前未注册）

- `/pi worlds create <name> <dimensionType> [generator] [seed]`
- `/pi worlds delete <name> confirm`
- `/pi worlds load <name>`
- `/pi worlds unload <name>`
- `/pi worlds tp <player> <name>`
- `/pi worlds time/weather ...`

### 权限

| 节点 | 默认 | 说明 |
|---|---|---|
| `pi.worlds.teleport` | true | `/world list|tp|info`（规划） |
| `pi.worlds.manage` | OP | 规则与多世界管理 |
| `pi.worlds.bypass` | OP | 预留：无视世界限制/边界（后续） |

- `/world` 与 `/pi worlds` 冲突时按全局命令冲突策略跳过，模块降级并记录 WARN。

## 10. 事件

```java
public final class PiWorldActionEvent extends Event implements ICancellableEvent {
    UUID actor;              // 可为 null（系统/启动加载）
    Action action;           // CREATE / DELETE / LOAD / UNLOAD / TELEPORT
    String world;            // 维度 key
    String backend;          // runtime | pool
    // getters
}

public final class PiWorldRuleChangeEvent extends Event implements ICancellableEvent {
    String world;
    String rule;
    String oldValue;
    String newValue;
    UUID actor;
}
```

- 在主线程、动作执行前触发；取消即拒绝。
- 生命周期事件不可修改存档内容。
- 规则变化事件在覆盖设置/重置时触发；全局传播不触发（避免噪声）。
- **当前实现**：`PiWorldRuleChangeEvent` 已实现；`PiWorldActionEvent` 随多世界生命周期一起规划。

## 11. 持久化

- 世界元数据：`worlds.yml`。
- 世界存档：runtime 为 `<serverRoot>/pi_worlds/<name>/`；pool 为对应槽位存档。
- 规则覆盖：`worlds.yml`。
- 时间/天气策略：`worlds.yml`。
- 池分配：`worlds.yml`（`pool_slot`）或固定映射。
- 不新建 SQLite 表；不改原版 `server.properties`。
- 删除世界只删受管目录，不触碰原版/模组维度。

## 12. 热重载与重启边界

| 变更 | 生效 |
|---|---|
| 规则覆盖 set/reset | 立即；必要时附加/解绑 RuleSet |
| 全局 `/gamerule` | 原版立即；非覆盖规则在 ≤1s 内同步到附加世界 |
| 时间/天气策略 | 立即（调度器启动/停止） |
| `load_on_start` / 显示名 / 边界 | 立即或下次加载 |
| create/delete/load/unload | 运行期立即（runtime/pool 后端） |
| `backend` 切换 | 需重启（且需先卸载受管世界） |
| `pool.size` | 需重启 |
| 维度类型 / 生成器 / 种子 | 需重建世界；修改现有世界需删除重建 |
| 删除世界存档 | 不可恢复 |

## 13. 兼容与降级

- **原版维度**：可附加规则、可列表/传送；不可删除/卸载。
- **模组/datapack 维度**：可附加规则；生命周期不归本模块管理。
- **其他多世界模组**：v1 不迁移、不接管；`provider: auto` 检测到已知管理模组时 `STANDBY`（避免抢世界），默认 `provider: internal` 只记录 WARN 并继续。
- **客户端同步**：runtime 后端依赖未知维度 key 可被客户端接受；不通过则自动使用 pool 槽位。
- **Mixin 兼容**：无附加 RuleSet 时 `getGameRules()` 原样返回，不改变其他模组行为。
- **命令冲突**：`/world` 与其他模组冲突时跳过别名；`/pi worlds` 不受影响。

## 14. Spike 门禁（编码前必须完成）

1. **Gate A**：runtime 构造带原版维度类型的新维度，在线客户端能传送进入并正常渲染/交互。
2. **Gate B**：runtime 加载/卸载世界时玩家迁移、存档保存、storage 关闭、无残留 tick。
3. **Gate C**：删除世界目录后重新创建同名世界，数据不串、不残留。
4. **Gate D**：RuleSet 附加后，`/gamerule` 全局变更只影响未覆盖值；解绑后回到全局。

- A/C 失败 → 默认 `backend: pool`，`pool.size` 至少 1；契约其余部分不变。
- B 失败 → `unload` 改为“需重启”并在文档/命令中明确。
- D 失败 → 规则层回退为“附加即快照”，不承诺全局传播，需重新评审。

## 15. 验收

1. 无 `worlds.yml` 受管世界、无规则覆盖：服务器行为与纯原版一致；`/world list` 只读展示原版维度。
2. 给 nether 设置 `keepInventory=false`：主世界仍为 true；nether 为 false；未覆盖规则跟随全局。
3. `/gamerule keepInventory false` 后，未覆盖世界变化；nether 覆盖保持不变；`reset` 后跟随全局。
4. runtime 创建世界 → 玩家传送进入 → 卸载（玩家被迁移）→ 再加载，存档保留。
5. 删除世界需确认；删除后同名重建为空世界。
6. `time/weather fixed` 只影响目标世界；`inherit` 世界保持原版。
7. `/pi worlds reload` 更新规则/时间/天气/显示名；backend/pool size 变更提示重启。
8. 重启后受管世界、规则覆盖、时间/天气、池分配保持不变。
9. 权限不足与冲突命令有明确提示。
10. 其他模组读取 `level.getGameRules()` 得到该世界有效规则。

## 16. 实现阶段

| 阶段 | 内容 | 前置 | 状态 |
|---|---|---|---|
| 0 | Spike A–D | 无 | 完成（见 §17） |
| 1 | RuleSet + mixin + `/pi worlds rules` + 持久化 | Gate D | **完成（规则层 v1）** |
| 2 | runtime 生命周期（create/load/unload/tp/delete） | Gate A/B/C | 暂停：runtime 构造触发 chunk/POI 死锁 |
| 3 | pool / 外部多世界模组 | 重新 spike | 待做 |
| 4 | 时间/天气策略 | 阶段 1 | 待做 |
| 5 | 文档、RCON/客户端验收、热重载矩阵 | 2–4 | 部分完成（规则层） |

## 17. Spike 结果（2026-12-05，NeoForge 21.1.265）

临时入口：`/piworldspike ...`，仅在启动参数 `-Dpi.spike=true` 时注册；mixin 默认无附加时透传。

| Gate | 结果 | 证据 / 备注 |
|---|---|---|
| A 运行时创建 + 客户端进入 | **通过（视觉 F3 待确认）** | 以主世界 `LevelStem` 的类型 + 生成器构造 `pi:spike_test`；Dev 客户端自动连接后传送进入，客户端持续运行约 4.5 分钟，期间正常执行聊天命令（天气/tpa/pi tools），无断线/崩溃；`/execute in pi:spike_test` 与 `fill` 均成功。 |
| B 运行期卸载（含玩家） | **通过** | unload 时 Dev 自动迁回 `minecraft:overworld`（`data get entity Dev Dimension` 验证）；重新 load + tp 成功。 |
| C 删除后同名重建 | **通过** | 卸载后删除 `world/dimensions/pi/spike_test`，再次 create/load 成功；目录无残留。 |
| D RuleSet 覆盖 / 传播 / 解绑 | **通过** | attach 后 `rulesHash` 变化，`keepInventory=false` 在全局 true 下保持；未覆盖的 `doDaylightCycle` 通过 `/piworldspike sync` 同步；reset 后 hash 回到全局共享实例。 |

已知问题（进入正式实现前必须处理）：

1. **首次创建阻塞主线程约 9 秒**（spawn/chunk 准备）；正式实现需要异步准备或在可接受时机后台建世界，避免 tick 卡顿。
2. **出生点计算错误**：spike 直接复用主世界 spawn 坐标 + 高度图，得到 y=-63；正式实现必须为受管世界设置独立安全出生点。
3. 传送后出现 `moved too quickly` WARN（位置跨度大），需要传送后校正/忽略位移检查。
4. 传播在 spike 中使用手动 `/sync`；正式实现需 20 tick 调度（契约 §6.2）。
5. 反射访问 `MinecraftServer.levels/storageSource/executor`；正式实现应集中封装并做失败降级（AT 或受控反射）。
6. 客户端未知 dimension key 已被接受（无注册表条目），但 F3 视觉确认仍需一次人工确认。
7. 创建时复用主世界 `ChunkGenerator` 实例；正式实现应构造独立生成器，避免跨世界状态共享。
8. **spike 卸载/删除没有 chat 提示**，仅静默传送；正式实现必须按 §7.2/§7.3 通知玩家。
9. 正式实现必须满足 §18 的线程/性能约束，不能把 spawn/chunk 准备阻塞在主线程。

结论：runtime 反射构造 `ServerLevel` 会破坏原版 chunk/POI 初始化顺序，正式实现暂停多世界生命周期；当前交付**规则层 v1**，后续评估最小预注册池或现成多世界模组。

### 规则层 v1 验收（2026-12-05）

- 默认无覆盖：所有维度 `getGameRules()` 返回原版共享实例。
- `/pi worlds rules minecraft:the_nether set keepInventory false` 后：该维度 effective=false，全局仍 true；其他维度仍 true。
- 全局 `/gamerule doDaylightCycle false` 后 ≤20 tick，未覆盖维度同步；nether 的 keepInventory 覆盖保持；`reset` 后回到全局。
- `/pi worlds reload` / `/pi reload` 生效；`worlds.yml` 仅保存 `rules`；不注册任何 create/delete/load/unload/tp 命令。
- 服务端回归通过；未启动客户端。

## 18. 线程与性能

- **服务端不使用 GPU**：GPU 只参与客户端渲染。本模块不做客户端渲染、不承诺 GPU 加速。
- **主线程禁止阻塞**：`create/load` 的 spawn/chunk 准备不得在服务器主 tick 中 `join`；spike 的 9 秒阻塞不可接受。
  - 使用 1.21.1 的 worker executor / chunk 任务管线做后台准备；
  - `create` 先返回“preparing”，准备完成后切回主线程注册可传送状态；
  - 需要等待时用 `CompletableFuture` 回调切回主线程，禁止 `get()/join()` 阻塞 tick。
- **并行**：利用原版并行区块生成与 worker 池，不自行创建无界线程池；规则/时间/天气同步最多每 20 tick 一次。
- **I/O**：配置写入、目录删除使用 `Scheduler.async`；删除世界前先卸载并确认无玩家。
- **Java 21 虚拟线程**：可用于独立阻塞 I/O；不得用于区块生成/世界状态操作（需要原版 worker 语义）。
- **事件/命令**：只做轻量调度，重活转异步；回调回到主线程再改世界/玩家状态。
- **可观测**：创建/卸载记录耗时；超过阈值 WARN；`/pi worlds info` 显示 preparing/loading 状态。

## 19. 验收（线程与提示）

1. 卸载/删除有人世界时，玩家先收到 chat（可选 title/音效）再被迁移，不会静默传送。
2. 运行时创建世界不在主线程阻塞；服务器 tick 无 >5s 卡顿（spike 9s 阻塞为反例）。
3. 创建中的世界状态为 `preparing`，完成后才允许传送。
4. 规则/时间/天气同步频率不超过 20 tick；无玩家世界不产生额外调度。

**Why:** 1.21.1 的 GameRules 全局共享与维度注册表冻结决定了不能照搬 Bukkit 多世界；runtime-first + 最小预注册池能在不牺牲默认原版行为的前提下提供热创建/删除，并保持规则层可扩展。

**How to apply:** 先完成 §14 spike 再编码；任何无法 runtime 的项必须在 §12 明确标注“需重启”；规则层无附加时不得改变原版行为。