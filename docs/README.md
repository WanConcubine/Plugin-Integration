# Plugin-Integration 文档

- [调研：常用服务端插件](research/common-server-plugins-survey.md)
- [设计：模块系统](design/module-system.md)

## 契约

- [契约索引与通用约定](contracts/README.md)
- [模块 SPI](contracts/module-spi.md)
- [core 服务接口](contracts/core-services.md)
- [事件](contracts/events.md)
- [配置](contracts/config.md)
- [数据](contracts/data.md)
- [命令与权限](contracts/commands-permissions.md)
- [外部集成](contracts/integrations.md)
- [兼容性与支持范围](contracts/compatibility.md)
- [模块行为契约](contracts/modules.md)
- [commands 模块契约](contracts/commands.md)
- [worlds 模块契约（多世界 + 每世界规则）](contracts/worlds.md)
- [EssentialsX 覆盖矩阵](contracts/essentialsx-coverage-matrix.md)
- [模块与对标插件映射](contracts/module-plugin-map.md)

## 状态

- 2026-12-04：调研与设计完成草案；契约 v1.0-rc（软冻结）；开始工程骨架。
- 2026-12-05：骨架完成并验证：Gradle 8.8 + NeoForge 21.1.265 + ModDevGradle 2.0.148；`build`、dev server 启动、`/pi status`、模块 on/off、在线模式 auth 待机、干净 `stop` 均通过。
- 2026-12-05：audit v1（SQLite）功能完成并验证：方块/容器/命令/会话记录、经济流水镜像监听、lookup、单方块与容器快照回滚（冲突检测/force）、保留期清理、批量回滚；MySQL 存储、玩家背包回收、实体/掉落物追踪不在 v1。
- 2026-12-05：新增[模块与对标插件映射](contracts/module-plugin-map.md)（含模组替代与降级/待机规则）。
- 2026-12-05：新增 [EssentialsX 覆盖矩阵](contracts/essentialsx-coverage-matrix.md) 与 [commands 模块契约](contracts/commands.md)；修正 `/tp` 跨维度说明，`/tppos`、`/tphere` 纳入 commands v1。
- 2026-12-05：placeholders v1 完成并验证：内置玩家/服务器占位符、economy_balance、缓存/递归/长度配置、`/pi placeholders list|parse`、配置生成；`pi:claims_count` 待 ClaimProvider 计数 API。
- 2026-12-05：commands 定为 P0（契约完成，实现排在 placeholders 之后）。
- 2026-12-05：commands v1 完成（34 条命令）：家/传送点/tpa/back/rtp/top/jump/信息/实用工具/tppos/tphere/fly 等；SQLite 落表，控制台回归与 warps 持久化验证通过；真实玩家流程待客户端实测。
- 2026-12-05：menus v1 完成：配置菜单、默认 main、占位符、动作/条件、点击冷却、`PiMenuOpenEvent`、`/pi menu reload`；加载/reload 验证通过，GUI 点击待客户端实测。
- 2026-12-05：economy v1（虚拟经济 + GUI 商店）完成：账户/余额/存取/转账/baltop、`/balance|/pay|/baltop|/shop`、`/pi economy ...`、流水与审计镜像、乐观锁单事务；RCON 验证 give/take/set/pay、失败路径、热启停与持久化。LC/Impactor 适配器待办（检测到外部经济时 STANDBY）；商店 GUI 与上线初始余额待客户端冒烟。
- 2026-12-05：chat v1 完成：公共聊天格式（prefix/suffix/nickname/placeholders）、`PiChatFormatEvent`、`/nick`、`/reply`、进服/退服消息、`/pi chat mute|unmute`（持久化/默认时长/永久/过期清理）、TAB 检测；原版 `/msg` 保持并做禁言拦截与 reply 追踪。RCON 验证禁言持久化/热启停；格式、欢迎语与昵称显示待客户端冒烟。
- 2026-12-05：tools v1 完成：MOTD（热更新/写回/重启保持）、维护模式（登录踢出/落盘）、invsee/enderchest GUI（默认只读）、礼包 `/kit` + 冷却持久化 + 管理员 give/list、经济排行榜。RCON + Server List Ping 验证 MOTD/维护/礼包配置/top；GUI 与登录踢出待客户端冒烟。
- 2026-12-05：`/pi reload` 升级为**全 ACTIVE 模块配置热重载**：audit/commands/menus/economy/chat/tools/placeholders 实现 `reloadConfig()`；MOTD、货币、冷却、保留期、占位符 unknown 等现场验证生效，数据与余额不重置。
- 2026-12-05：claims v1（内部圈地）完成：区块领地创建/删除/列表/信任/flags、`max_claims`/`claim_cost`、`PiClaimActionEvent`、`pi_claims_count`、`/pi tools top claim`；强制 build/break/interact/pvp/explosion，mob_griefing/entry/item_pickup 暂只存配置。OPAC/FTB 适配器待办（检测到外部圈地时 STANDBY）。RCON 验证列表/flag/删除/排行；玩家路径与保护事件待客户端冒烟。
- 2026-12-05：新增 [worlds 模块契约](contracts/worlds.md)：多世界 runtime-first、最小预注册池兜底、每世界 GameRules 附加覆盖（默认原版）、时间/天气策略与 spike 门禁；未实现。
- 2026-12-05：worlds spike 完成：runtime 创建/卸载/删除/同名重建通过；Dev 客户端进入 `pi:spike_test` 并持续正常操作，无断线；mixin 规则覆盖/传播/解绑通过。已知问题：首建约 9s 主线程阻塞、出生点错误、需异步准备；池默认改为 0。详见 worlds.md §17。
- 2026-12-05：worlds 契约补充线程/性能与通知：服务端不使用 GPU；create/load 不得主线程阻塞；卸载/删除必须先 chat 提示（可配 title/音效）再迁移；新增 §18/§19。
- 2026-12-05：worlds **规则层 v1 完成**：mixin per-world GameRules、默认原版透传、20 tick 全局传播、`/pi worlds list|info|rules|reload`、`PiWorldRuleChangeEvent`、`worlds.yml rules` 持久化；RCON 验证覆盖/传播/reset/reload。多世界生命周期暂停：runtime 构造触发 chunk/POI 死锁，待最小池/现成模组 spike；相关命令暂不注册。
- 2026-12-05：`/help` 接管完成：默认替换原版帮助，中文分类/分页/命令详情/点击补全；`help.override_vanilla=false` 时保留原版并使用 `/pihelp`；RCON 验证分页、详情、原版命令回退与 `/pihelp`。
- 2026-12-20：菜单物品媒介：`menus.yml` 新增 `menu_item`（默认指南针，`custom_data.pi_menu_item` 标记，右键空气/方块打开 `main`，允许丢弃）；`/menu item` 仅在背包/副手/光标无菜单物品时发放 1 个；tools 礼包支持 `pi:menu_item` 特殊物品与 `auto_give`（`starter` 首次进服自动发放一次，落 `pi_tools_kit_auto_claims`）；`/pi reload` 热重载配置。实机验证通过。
- 2026-12-20：tools 礼包一次性领取与冷却写入改为异步落盘（失败重试 3 次并记 ERROR），登录/命令主线程不再 `.join()` 等待 SQLite。
- 2026-12-20：代码审查清理：菜单物品支持右键实体；菜单默认值收敛到 `MenuTriggerSettings`；保留菜单 id `item` 校验；登出清理 menus/shop 点击冷却、chat reply、commands AFK/TPA 状态；抽取 auto_give 发放 helper。
- 2026-12-20：架构收尾：`MenuItemService` 解耦 tools→menus；`Scheduler` owner 追踪 + 禁用自动 `cancelAll` + 任务异常日志；统一 `SchemaMigrations` 迁移器（tools schema v2）；`AsyncWrites` 共享重试写回，chat/claims/commands/economy 非事务写改异步；新增离线 JUnit 5 测试（settings 解析、迁移器、AsyncWrites 重试）。
- 2026-12-21：权限与显示组：新增 `permissions.yml`（`provider`、`fallback_builtin`、`groups`：priority/op_level/permission/prefix/suffix）；默认 OP 红名（`&c[OP] `）、普通玩家绿名（`&a`），suffix 可做称号；`chat.yml` 默认格式接入 `%prefix%%nickname%%suffix%`；新增 LuckPerms 5.4 桥接适配器（反射延迟加载、`compileOnly` 本地 jar、无 LuckPerms 时回退内置组/OP）；`/pi reload` 重建权限配置。
- 2026-12-21：维度可读名 + core 消息层骨架：新增 `MessageService`（`assets/pi/lang/zh_cn.yml` / `en_us.yml`，支持 `config/pi/lang/<lang>.yml` 覆盖与 `/pi reload` 热重载，未知语言回退 en_us、缺失 key 回退 zh_cn→key）；`/pi status|modules|reload` 接入消息层；新增内置占位符 `%pi_player_world_name%`（主世界/下界/末地 + 自定义维度美化 + `placeholders.yml` 的 `world_names` 覆盖），聊天默认格式切换为该可读名，`%pi_player_world%` 保持维度 id。
- 2026-12-21：i18n 全量收尾：help 条目/分页、commands/chat/economy/shop/claims/tools/menus/audit/worlds/placeholders 的运行时提示与报错全部迁入消息层并补齐 en_us；新增语言包 key 对齐单测。
- 2026-12-21：默认配置模板与设置缺省值本地化：`assets/pi/defaults/zh_cn|en_us/`（10 个模块配置 + menu-main.yml + shop.yml），ConfigService/MenuLoader/ShopLoader 按语言加载；Chat/Tools/Economy/MenuTrigger 设置缺省值与默认货币/商店标题迁入 `defaults.*` 消息键；Java 源码中已无硬编码用户可见中文（仅剩代码注释）。
- 当前：骨架 + audit v1 + placeholders v1 + commands v1 + menus v1 + economy v1 + chat v1 + tools v1 + claims v1 + worlds 规则层 v1 完成；`/help` 接管；下一步客户端冒烟与 worlds 生命周期路线评估。