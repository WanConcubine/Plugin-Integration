# core 服务接口契约

- 版本：v0.1
- 依赖：[module-spi.md](module-spi.md)
- 状态：Draft

## 1. 通用类型

```java
package dev.pi.api;

public final class PiException extends RuntimeException {
    private final ErrorCode code;
    public PiException(ErrorCode code, String message) { ... }
    public PiException(ErrorCode code, String message, Throwable cause) { ... }
    public ErrorCode code() { ... }
}

public enum ErrorCode {
    UNAVAILABLE,          // 服务或提供者不可用
    INVALID_CONFIG,       // 配置非法
    DEPENDENCY_MISSING,   // 依赖缺失
    STORAGE_ERROR,        // 存储失败
    PERMISSION_DENIED,    // 权限不足
    RATE_LIMITED,         // 触发限流
    CONFLICT,             // 冲突（重名、重复操作）
    NOT_FOUND,            // 目标不存在
    UNSUPPORTED,          // 提供者不支持该操作
    INTERNAL              // 未分类内部错误
}

public record PiResult<T>(boolean ok, T value, ErrorCode error, String message) {
    public static <T> PiResult<T> ok(T value) { ... }
    public static <T> PiResult<T> fail(ErrorCode code, String message) { ... }
}
```

线程标注（文档约定，不引入额外依赖）：

- `@ServerThread`：只能在服务端主线程调用。
- `@AsyncSafe`：线程安全，可在异步线程调用。
- 未标注：默认主线程。

## 2. PermissionService

```java
package dev.pi.api.permission;

public interface PermissionService {

    boolean isAvailable();

    String providerId(); // "vanilla" | "luckperms" | "ftb-ranks"

    @AsyncSafe
    boolean has(UUID player, String node);

    @AsyncSafe
    String prefix(UUID player);   // 无前缀返回空串

    @AsyncSafe
    String suffix(UUID player);

    @AsyncSafe
    int opLevel(UUID player);     // 0-4
}
```

契约：

- 节点语法 `[a-z0-9._-]+`；非法节点抛 `PiException(INVALID_CONFIG)`。
- 未加载的玩家返回 `false` / 空串 / `0`，不抛异常。
- 提供者不可用时不抛异常，返回安全默认值；`isAvailable() == false`。
- 实现可以缓存；缓存失效由提供者事件驱动。
- 不得在查询中执行阻塞 I/O。

实现（2026-12-21）：

- 配置文件 `permissions.yml`：`provider: auto|luckperms|vanilla`、`fallback_builtin`、`groups`（priority / op_level / permission / prefix / suffix）；按 priority 从高到低取第一个满足的组。
- 默认内置组：`op`（`&c[OP] `，OP 等级 ≥2 红名）与 `player`（`&a`，普通玩家绿名）；`prefix` 末尾颜色码延续到聊天格式中的玩家名，`suffix` 可用于称号。
- LuckPerms 存在且 `provider != vanilla`：通过反射延迟加载 `dev.pi.integration.luckperms.LuckPermsAdapter`；`has` 使用 LuckPerms 判决（`UNDEFINED` 回退 OP）；`prefix/suffix` 优先 LuckPerms 元数据，空值时按 `fallback_builtin` 回退内置组。
- 无 LuckPerms 时 `providerId = vanilla`，`has` 回退 OP 等级 2+；内置组仍生效（聊天颜色/称号不依赖 LuckPerms）。
- `/pi reload` 重新读取 `permissions.yml` 并重试 LuckPerms 适配器。

## 3. EconomyService

```java
package dev.pi.api.economy;

public interface EconomyService {

    boolean isAvailable();

    String providerId(); // "virtual" | "lightmans" | "impactor"

    CurrencyInfo currency();

    @AsyncSafe
    long balance(UUID account);

    @ServerThread
    EconomyResult withdraw(UUID account, long amount, String reason, String reference);

    @ServerThread
    EconomyResult deposit(UUID account, long amount, String reason, String reference);

    @ServerThread
    EconomyResult transfer(UUID from, UUID to, long amount, String reason, String reference);

    @AsyncSafe
    List<BalanceEntry> top(int limit);
}

public record CurrencyInfo(String id, String name, String symbol, int decimals) {}

public record EconomyResult(Status status, long balanceAfter, String message) {}

public enum Status {
    SUCCESS,
    INSUFFICIENT_FUNDS,
    ACCOUNT_MISSING,
    UNAVAILABLE,
    REJECTED,
    ERROR
}

public record BalanceEntry(UUID account, String name, long balance) {}
```

契约：

- 金额一律为最小单位（`BIGINT`），`decimals` 只用于展示；禁止浮点。
- `amount <= 0` 抛 `PiException(INVALID_CONFIG)`。
- 变更操作必须在主线程；读操作线程安全。
- `transfer` 必须原子：要么双方都成功，要么都不变。
- 默认不允许负余额；提供者不支持负余额时返回 `INSUFFICIENT_FUNDS`。
- 外部提供者不支持某操作时返回 `UNAVAILABLE` / `UNSUPPORTED`，不得伪装成功。
- 所有变更触发 [经济事件](events.md)。
- 适配外部经济时，模块不得直接写内置账户表。

## 4. PlaceholderService

```java
package dev.pi.api.placeholder;

public interface PlaceholderService {

    boolean isAvailable();

    String resolve(String template, PlaceholderContext context);

    void register(String namespace, String key, PlaceholderProvider provider, Object owner);

    void unregisterAll(Object owner);

    void configure(PlaceholderSettings settings);

    Collection<String> keys();
}

@FunctionalInterface
public interface PlaceholderProvider {
    String resolve(PlaceholderContext context);
}

public record PlaceholderContext(UUID player, String world, BlockPos pos) {}

public record PlaceholderSettings(int cacheTicks, int maxRecursion, int maxLength, String unknown) {}
```

契约：

- 语法：`%<namespace>_<key>%`；内置命名空间固定为 `pi`，例如 `%pi_player_name%`。
- 未注册或解析失败返回 `settings.unknown()`（默认空串）；可在 debug 日志中记录一次。
- 缓存：按 `cache_ticks` 缓存 `(template, player, world, pos)`；默认 1 tick。
- 递归解析深度上限 `max_recursion`（默认 8）；超过停止并返回当前结果。
- 结果长度上限 `max_length`（默认 256）；超出截断。
- provider 必须非阻塞、无 I/O；单次解析目标 < 1 ms。
- `keys()` 返回内置 + 已注册键（`namespace:key`），供诊断命令使用。
- `register` 时命名空间/键冲突覆盖同键；同一 owner 可覆盖自己的键。
- `unregisterAll(owner)` 在模块 `onDisable` 时由 core 自动调用。

内置占位符（v1）：

| 占位符 | 说明 |
|---|---|
| `%pi_player_name%` | 玩家名 |
| `%pi_player_uuid%` | UUID |
| `%pi_player_world%` | 维度 id（如 `minecraft:overworld`，机器用途） |
| `%pi_player_world_name%` | 维度可读名：`world_names` 覆盖 > 语言包 `dimension.<ns>.<path>` > 美化路径回退 |
| `%pi_player_x/y/z%` | 坐标（整数） |
| `%pi_server_online%` | 在线人数 |
| `%pi_server_max%` | 最大人数 |
| `%pi_economy_balance%` | 经济余额（placeholders 模块注册；economy 不可用时为空） |
| `%pi_claims_count%` | 领地数量（claims 不可用时为空） |

## 5. ClaimProvider

```java
package dev.pi.api.claim;

public interface ClaimProvider {

    boolean isAvailable();

    String providerId(); // "internal" | "opac" | "ftb-chunks"

    @AsyncSafe
    Optional<ClaimInfo> claimAt(String world, int chunkX, int chunkZ);

    @AsyncSafe
    boolean isAllowed(UUID player, ClaimAction action, String world, BlockPos pos);

    @AsyncSafe
    default int count(UUID player) { return 0; }

    @AsyncSafe
    default List<ClaimCount> top(int limit) { return List.of(); }
}

public record ClaimCount(UUID owner, int claims) {}

public record ClaimInfo(
    UUID owner,
    Set<UUID> trusted,
    Map<String, String> flags,   // 值统一为字符串，如 "deny"
    String providerId
) {}

public enum ClaimAction {
    BUILD, BREAK, INTERACT, PVP, EXPLOSION, ENTRY, ITEM_PICKUP
}
```

契约：

- 只读接口；圈地创建/删除由 claims 模块自己的 API（不在此接口）。
- 查询线程安全；不得阻塞。
- 外部提供者（OPAC / FTB Chunks）存在时，claims 模块保持 `ACTIVE` 但关闭自带圈地，仅通过本接口读取。
- `isAllowed` 在提供者不可用时返回 `false`（安全默认），并记录一次降级日志。
- flags 使用统一键名（见 [modules.md](modules.md)），提供者负责映射。

## 5.1 MenuItemService

```java
package dev.pi.api.menu;

public interface MenuItemService {

    boolean isAvailable();

    ItemStack createMenuStack(ServerPlayer player); // 不可用时返回 ItemStack.EMPTY
}
```

契约：

- 由 menus 模块在启用时安装、禁用时卸载；其它模块（如 tools 礼包）只依赖本接口，不直接引用 `MenusModule`。
- 主线程调用；返回当前配置生成的菜单物品（带 `custom_data.pi_menu_item` 标记）。
- 不可用或 `menu_item.enabled=false` 时 `isAvailable()==false`，`createMenuStack` 返回空物品。

## 5.2 MessageService（i18n 骨架）

```java
package dev.pi.api.message;

public interface MessageService {

    String get(String key, Object... args);          // {} 顺序占位符
    default String getColored(String key, Object... args); // & -> §
    boolean has(String key);
    String language();
    Collection<String> languages();
    void reload();
}
```

契约（2026-12-21 骨架）：

- 内置语言包位于 jar：`assets/pi/lang/zh_cn.yml`、`assets/pi/lang/en_us.yml`（扁平 key/value YAML）。
- 可选覆盖文件：`config/pi/lang/<lang>.yml`（只覆盖出现的 key）；`/pi reload` 重新读取语言配置与覆盖文件。
- 语言由 `modules.yml` 的 `language` 决定；未知语言 WARN 并回退 `en_us`；缺失 key 顺序：当前语言 -> `zh_cn`（en_us 缺失时）-> key 本身。
- 当前已迁移：core `/pi status|modules|reload`、`/help` 全部条目与分页文案、commands/chat/economy/shop/claims/tools/menus/audit/worlds/placeholders 的所有运行时提示与报错、维度显示名（`dimension.*`），以及设置缺省值与默认配置模板（`defaults.*`）。
- 默认配置文件模板与示例菜单/商店位于 `assets/pi/defaults/<lang>/`（zh_cn / en_us），首次启动按 `language` 选择；已生成文件不会被改写。
- 模块通过 `ModuleContext.messages()` 获取；不自行读取语言文件。
- 维度可读名优先 `placeholders.yml` 的 `world_names` 覆盖，其次语言包 `dimension.<namespace>.<path>`（如 `dimension.minecraft.overworld`），最后回退美化路径（`_` 转空格，非 `minecraft` 命名空间带前缀）。

## 6. Storage

```java
package dev.pi.api.storage;

public interface Storage {

    StorageNamespace namespace(String moduleId);

    CompletableFuture<Void> migrate(StorageNamespace ns);
}

public interface StorageNamespace {

    String table(String name); // 自动加 pi_<module>_ 前缀

    @AsyncSafe
    CompletableFuture<Integer> execute(String sql, Object... params);

    @AsyncSafe
    CompletableFuture<List<Row>> query(String sql, Object... params);

    @AsyncSafe
    CompletableFuture<Long> insert(String sql, Object... params);

    @AsyncSafe
    CompletableFuture<PiResult<Void>> transaction(Consumer<Transaction> work);
}

public interface Transaction {
    int execute(String sql, Object... params);
    long insert(String sql, Object... params);
    List<Row> query(String sql, Object... params);
}

public interface Row {
    String getString(String column);
    int getInt(String column);
    long getLong(String column);
    boolean getBoolean(String column);
    Optional<String> getStringOpt(String column);
}
```

契约：

- 模块不得自行打开 JDBC 连接或创建线程池。
- SQL 必须使用参数绑定；禁止字符串拼接用户输入。
- 表名通过 `namespace.table(name)` 获取，禁止硬编码前缀。
- 默认 SQLite（WAL）；可选 MySQL；同一逻辑 schema，方言差异在 core 内处理。
- 事务只允许在异步线程执行；不得从主线程阻塞等待。
- 迁移只前进；失败时保留原状态并报告。
- 连接生命周期由 core 管理；模块不得关闭共享连接。
- 关闭服务器时 core 负责刷新队列。

补充（2026-12-20）：

- `SchemaMigrations.apply(namespace, module, migrations)` 提供统一版本迁移：自动建 `pi_schema_version`、按版本在事务内执行未应用的语句并更新版本；失败回滚本次迁移。
- `AsyncWrites.submit(logger, description, supplier)` 提供非事务性写回的异步提交：内存先记、后台执行，失败重试 3 次（200/400ms 退避）后记 ERROR。
- 经济交易/余额查询仍同步等待事务结果（v1 正确性边界）；模块启用阶段的初始化加载仍同步完成。

## 7. Scheduler

```java
package dev.pi.api.schedule;

public interface Scheduler {

    void onServer(Runnable task);

    void onServerLater(Object owner, int delayTicks, Runnable task);

    RepeatingTask repeatOnServer(Object owner, int intervalTicks, Runnable task);

    CompletableFuture<Void> async(Runnable task);

    void cancelAll(Object owner);
}

public interface RepeatingTask {
    void cancel();
    boolean isRunning();
}
```

契约：

- 所有延时/周期任务必须传入 owner（通常是模块实例）；`onDisable` / 失败清理时由 core 自动 `cancelAll(owner)`，并显式取消所有已登记的 `ScheduledFuture`。
- `onServer*` 必须保证在主线程执行；`async` 使用 core 共享线程池。
- 任务异常必须捕获并记录，不得中断调度循环。
- 禁止在任务中阻塞主线程；I/O 使用 `async`。

## 8. CommandRegistrar 与 EventRegistrar

```java
package dev.pi.api.command;

public interface CommandRegistrar {
    void register(Object owner, brigadier.Command command, Set<String> aliases);

    /** 把模块子命令挂到已存在的父命令下，例如 /pi audit。 */
    void registerSubcommand(Object owner, String parent, LiteralArgumentBuilder<CommandSourceStack> subcommand);
}
```

```java
package dev.pi.api.event;

public interface EventRegistrar {
    void register(Object owner, Object listener);
    void unregisterAll(Object owner);
}
```

契约：

- 命令在 `onRegister` 阶段注册；core 保证该阶段可用。
- 命令执行时必须自行检查模块状态（core 提供 `ModuleManager.isActive(id)`）。
- 别名冲突：core 记录 WARN；按配置决定是否注册；不得静默覆盖其他模组命令。
- 监听器按 owner 管理；`unregisterAll` 幂等。
- 事件只在主线程分发；监听器不得抛异常（core 会捕获并记录，但视为违约）。

## 9. IntegrationRegistry

```java
package dev.pi.api.integration;

public interface IntegrationRegistry {

    boolean isLoaded(String modId);

    String version(String modId); // 未加载返回空串

    <T> Optional<T> adapter(Class<T> type);
}
```

契约：

- `isLoaded` 只做模组存在性检测，不触发类加载。
- `adapter` 返回已初始化的适配器；失败返回空，不抛异常。
- 适配器在独立包内，禁止被模块直接引用实现类。

## 10. 线程矩阵

| 服务 | 读 | 写 | 备注 |
|---|---|---|---|
| PermissionService | 任意 | - | 提供者需线程安全 |
| EconomyService | 任意 | 主线程 | 原子变更 |
| PlaceholderService | 主线程 | 主线程 | 注册在主线程；解析建议主线程 |
| ClaimProvider | 任意 | - | 只读 |
| Storage | 异步 | 异步 | 主线程禁止阻塞等待 |
| Scheduler | 主线程 | 主线程 | 任务内自行区分线程 |
| Command/Event 注册 | 主线程 | 主线程 | 启动阶段 |

## 11. 验收

1. 权限提供者缺失时返回 OP 回退，不抛异常。
2. 经济转账并发/重复调用不会双花；余额与流水一致。
3. 占位符递归与未知键不会卡死或抛异常。
4. 圈地提供者不可用时 `isAllowed` 返回 `false`。
5. 存储 SQL 注入用例被参数绑定阻断。
6. 主线程调用存储不会同步等待数据库。
7. 模块禁用后任务、监听器、占位符注册全部清理。
8. 外部适配器初始化失败时服务标记不可用，模块降级/待机。