# 数据契约

- 版本：v0.1
- 引擎：SQLite（默认）/ MySQL 8+（可选）
- 状态：Draft

## 1. 位置与连接

- SQLite：`world/pi/pi.db`（随世界目录备份）。
- MySQL：连接信息在 `audit.yml` 的 `storage.mysql`（其他模块共用同一连接池）。
- 连接池、事务、方言差异由 core 处理；模块不直接持有连接。

## 2. 通用约定

| 项 | 约定 |
|---|---|
| 表前缀 | `pi_<module>_`（由 `StorageNamespace.table()` 生成） |
| UUID | `TEXT`，标准 36 字符格式 |
| 时间 | `BIGINT`，epoch 毫秒 |
| 布尔 | `INTEGER`，0/1 |
| 金额 | `BIGINT`，最小货币单位 |
| 坐标 | `INTEGER` |
| 维度 | `TEXT`，维度 id（如 `minecraft:overworld`） |
| JSON | `TEXT`，UTF-8 |
| 字符串 | `TEXT`；需要索引的短字符串限制长度 |

## 3. 版本表

```sql
CREATE TABLE IF NOT EXISTS pi_schema_version (
    module     TEXT PRIMARY KEY,
    version    INTEGER NOT NULL,
    applied_at BIGINT  NOT NULL
);
```

- 每个模块独立版本号。
- 迁移按版本递增执行；成功后写回版本与时间。
- 迁移失败：回滚当前迁移（事务内），保留旧版本，模块 `FAILED` 并记录原因。

## 4. 审计（audit）

```sql
CREATE TABLE pi_audit_records (
    id           INTEGER PRIMARY KEY AUTOINCREMENT,  -- MySQL: BIGINT AUTO_INCREMENT
    ts           BIGINT  NOT NULL,
    action       TEXT    NOT NULL,   -- block_break / block_place / container_take / container_put / container_change / command / session_join / session_quit / economy_transaction / purge / rollback
    player_uuid  TEXT,
    player_name  TEXT,
    world        TEXT    NOT NULL,
    x            INTEGER NOT NULL,
    y            INTEGER NOT NULL,
    z            INTEGER NOT NULL,
    target_id    TEXT,                -- 方块/容器/命令标识
    old_state    TEXT,                -- 方块状态或物品快照（JSON）
    new_state    TEXT,
    item_data    TEXT,                -- 物品 NBT/Snbt（JSON）
    source       TEXT,                -- player / console / system
    rolled_back  INTEGER NOT NULL DEFAULT 0,
    rollback_of  INTEGER              -- 指向被回滚记录的 id（可为空）
);

CREATE INDEX pi_audit_ts        ON pi_audit_records(ts);
CREATE INDEX pi_audit_pos       ON pi_audit_records(world, x, z, ts);
CREATE INDEX pi_audit_player    ON pi_audit_records(player_uuid, ts);
CREATE INDEX pi_audit_action    ON pi_audit_records(action, ts);

CREATE TABLE pi_audit_container_slots (
    record_id INTEGER NOT NULL,
    side      TEXT    NOT NULL,   -- before | after
    slot      INTEGER NOT NULL,
    item      TEXT,               -- 完整 ItemStack JSON；NULL 表示空槽
    PRIMARY KEY (record_id, side, slot)
);

CREATE INDEX pi_audit_snap_record ON pi_audit_container_slots(record_id);
```

契约：

- 只追加，不原地修改；回滚通过新增记录表达。
- `old_state` / `new_state` / `item_data` 使用 JSON，包含足够的恢复信息。
- 容器快照按 `before` / `after` 两侧、逐槽位存储完整 ItemStack（含数据组件）；`NULL` 表示空槽。
- 冲突检测：回滚容器前比较当前容器与 `after` 快照；不一致时默认拒绝，需 `confirm force`。
- 容器回滚只恢复容器，不回收玩家物品（存在复制风险，命令会提示）。
- 批量写入：默认每 1 秒或每 200 条刷盘；关服强制刷盘。
- 保留期：`retention_days`（默认 30），按批删除（每批 5000 条），删除同样写入审计（`action=purge`）。
- 查询必须分页；单页默认 10 条，最大 50 条。

## 5. 经济（economy）

```sql
CREATE TABLE pi_economy_accounts (
    account_uuid TEXT PRIMARY KEY,
    name         TEXT,                        -- 最近一次已知玩家名，用于 baltop
    balance      BIGINT  NOT NULL,
    updated_at   BIGINT  NOT NULL,
    version      INTEGER NOT NULL DEFAULT 0   -- 乐观锁
);

CREATE TABLE pi_economy_transactions (
    id                 INTEGER PRIMARY KEY AUTOINCREMENT,
    ts                 BIGINT  NOT NULL,
    from_uuid          TEXT,
    to_uuid            TEXT,
    amount             BIGINT  NOT NULL,
    reason             TEXT    NOT NULL,
    reference          TEXT,
    module_id          TEXT,
    provider_id        TEXT,
    from_balance_after BIGINT,
    to_balance_after   BIGINT,
    status             TEXT    NOT NULL
);

CREATE INDEX pi_economy_tx_ts ON pi_economy_transactions(ts);
CREATE INDEX pi_economy_tx_from ON pi_economy_transactions(from_uuid, ts);
CREATE INDEX pi_economy_tx_to ON pi_economy_transactions(to_uuid, ts);
CREATE INDEX pi_economy_balance_idx ON pi_economy_accounts(balance);
```

契约：

- 转账在单个事务内完成：扣款 + 入账 + 两条流水（或一条双边流水）。
- 乐观锁 `version` 防止并发覆盖；失败重试最多 3 次。
- 余额不得为负（除非 `allow_negative: true`）。
- 外部提供者模式下，本表不写入；只记录 `pi_economy_transactions` 中的镜像流水（可配置关）。
- `baltop` 走索引查询，限制返回条数。

## 6. 领地（claims）

```sql
CREATE TABLE pi_claims_claims (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    owner_uuid  TEXT    NOT NULL,
    world       TEXT    NOT NULL,
    chunk_x     INTEGER NOT NULL,
    chunk_z     INTEGER NOT NULL,
    flags       TEXT    NOT NULL DEFAULT '{}',
    created_at  BIGINT  NOT NULL,
    UNIQUE (world, chunk_x, chunk_z)
);

CREATE INDEX pi_claims_owner ON pi_claims_claims(owner_uuid);

CREATE TABLE pi_claims_trust (
    claim_id    INTEGER NOT NULL,
    player_uuid TEXT    NOT NULL,
    granted_at  BIGINT  NOT NULL,
    PRIMARY KEY (claim_id, player_uuid)
);
```

契约：

- 一个区块只能属于一个领地；`UNIQUE` 保证。
- flags 为 JSON，键名统一（见 [modules.md](modules.md)），值 `allow` / `deny` / 数字。
- 删除领地必须级联删除 trust。
- v1 仅内部 provider 写表；外部圈地适配器未实现，检测到 OPAC / FTB Chunks 时 claims `STANDBY`，不写本表。

## 7. 聊天（chat）

```sql
CREATE TABLE pi_chat_mutes (
    player_uuid   TEXT PRIMARY KEY,
    until         BIGINT NOT NULL,
    reason        TEXT,
    by_uuid       TEXT,
    created_at    BIGINT NOT NULL
);

CREATE TABLE pi_chat_nicknames (
    player_uuid TEXT PRIMARY KEY,
    nickname    TEXT NOT NULL,
    updated_at  BIGINT NOT NULL
);
```

## 8. 认证（auth）

```sql
CREATE TABLE pi_auth_accounts (
    player_uuid     TEXT PRIMARY KEY,
    username        TEXT NOT NULL,
    password_hash   TEXT NOT NULL,
    hash_algo       TEXT NOT NULL,   -- argon2id
    totp_secret     TEXT,
    created_at      BIGINT NOT NULL,
    last_login      BIGINT,
    failed_attempts INTEGER NOT NULL DEFAULT 0,
    locked_until    BIGINT
);

CREATE TABLE pi_auth_sessions (
    player_uuid TEXT PRIMARY KEY,
    ip          TEXT NOT NULL,
    expires_at  BIGINT NOT NULL
);
```

契约：

- 只存哈希，不存明文；`hash_algo` 记录算法与参数版本。
- 登录成功后更新 `last_login`、清零失败次数。
- 失败次数与锁定在事务内更新。

## 9. 工具（tools）

- kits、motd、maintenance 以配置为主；礼包冷却落表。

```sql
CREATE TABLE pi_tools_kit_cooldowns (
    player_uuid TEXT NOT NULL,
    kit         TEXT NOT NULL,
    until       BIGINT NOT NULL,
    PRIMARY KEY (player_uuid, kit)
);

CREATE TABLE pi_tools_kit_auto_claims (
    player_uuid TEXT NOT NULL,
    kit         TEXT NOT NULL,
    claimed_at  BIGINT NOT NULL,
    PRIMARY KEY (player_uuid, kit)
);
```

- `pi_tools_kit_auto_claims`：`auto_give: true` 礼包的一次性领取记录，保证每个玩家只自动发放一次。

- 排行榜：v1 基于经济余额查询；自定义计数（如击杀）后续版本再建表。

## 10. 迁移

- 每个模块通过 `SchemaMigrations.apply(namespace, module, migrations)` 维护 `(version, sql...)` 列表；统一创建 `pi_schema_version` 并在事务内前进版本。
- 当前版本：audit/chat/claims/economy/commands = 1，tools = 2（v2 为 `pi_tools_kit_auto_claims`）。
- 启动时（`onEnable`）检查版本并应用待执行迁移；迁移只允许前进，失败回滚本次迁移并中止模块启用。
- 大表变更（加索引、重建表）必须在维护模式下执行，并在日志中提示。

## 11. 并发与事务

- SQLite：启用 WAL；单写多读；写操作串行化。
- MySQL：连接池；事务隔离级别 READ_COMMITTED。
- 模块不得在事务中执行网络请求或长时间计算。
- 主线程不得等待数据库；读写通过异步 `CompletableFuture`，非事务写回使用 `AsyncWrites`；v1 例外：经济交易/余额查询与模块启动加载仍同步等待结果。

## 12. 备份与安全

- 回滚、清理、迁移前建议备份 `world/pi/pi.db`（文档提示）。
- SQL 全部参数绑定；表名白名单。
- 数据库密码只来自配置/环境变量，不写日志。
- 审计数据可能包含容器内容，按服务器隐私策略设置保留期。

## 13. 验收

1. SQLite / MySQL 逻辑 schema 一致。
2. 迁移失败不破坏旧数据。
3. 经济并发扣款无双花。
4. 审计回滚后可再次回滚（不产生重复应用）。
5. 保留期删除按批执行，不造成 tick 峰值。
6. 外部经济/圈地模式下不写对应内部表。