# 模块 SPI 契约

- 版本：v0.1
- 依赖：[core-services.md](core-services.md)、[events.md](events.md)
- 状态：Draft

## 1. 目标

定义模块与 core 之间的唯一接口。模块不得依赖其他模块的实现类，只能依赖本契约中的 SPI 与 core 服务。

## 2. 类型

```java
package dev.pi.api.module;

public enum ModuleMode { ON, AUTO, OFF }

public enum ModuleState {
    DISCOVERED,   // 已发现
    RESOLVED,     // 配置与依赖已解析
    REGISTERED,   // 命令与静态注册已完成
    ACTIVE,       // 正常执行业务
    STANDBY,      // 已注册，但环境不适用
    DISABLED,     // 配置关闭或依赖不可用
    FAILED,       // 初始化/运行异常，已隔离
    STOPPED       // 已停止
}

public record ModuleStatus(
    String id,
    ModuleMode mode,
    ModuleState state,
    boolean degraded,       // ACTIVE 但部分子功能关闭（如 TAB 接管聊天格式）
    String reason,          // 非 ACTIVE 或 degraded 时必须可读；否则为 null
    long lastTransitionAt   // epoch millis
) {}
```

## 3. 模块接口

```java
package dev.pi.api.module;

public interface PiModule {

    String id();

    default String displayName() { return id(); }

    /** 硬依赖：依赖必须 ACTIVE；否则本模块 DISABLED。 */
    default Set<String> hardRequires() { return Set.of(); }

    /** 软依赖：依赖不可用时降级运行。 */
    default Set<String> softRequires() { return Set.of(); }

    /** 同层初始化排序用，值越小越先。 */
    default int priority() { return 0; }

    /**
     * 一次性注册阶段。所有模块都会被调用（包括 disabled）。
     * 用于：注册命令、加载配置、声明存储迁移。
     * 约束：不假设服务器已启动；不得阻塞；不得注册监听器（放到 onEnable）。
     * 抛异常 -> 模块 FAILED。
     */
    void onRegister(ModuleContext ctx);

    /**
     * 激活阶段。仅 ACTIVE 模块调用。
     * 用于：注册事件监听器、启动任务、打开写入器。
     * 必须可重复调用（disable 后再 enable）。
     */
    default void onEnable(ModuleContext ctx) {}

    /**
     * 停用阶段。toggle off、关服、失败清理时调用。
     * 必须幂等；不得抛异常（异常仅记录日志）。
     */
    default void onDisable(ModuleContext ctx) {}

    default void onServerStarting(ModuleContext ctx) {}

    default void onServerStarted(ModuleContext ctx) {}

    default void onServerStopping(ModuleContext ctx) {}
}
```

## 4. 上下文

```java
package dev.pi.api.module;

public interface ModuleContext {

    PiModule module();

    ModuleConfig config();

    PiLogger logger();

    PermissionService permissions();
    EconomyService economy();        // 始终非空；isAvailable() 判断
    PlaceholderService placeholders();
    ClaimProvider claims();          // 始终非空；isAvailable() 判断
    MenuItemService menuItems();     // 始终非空；isAvailable() 判断（菜单物品由 menus 提供）
    MessageService messages();       // 始终非空；语言包与热重载由 core 管理
    Storage storage();

    Scheduler scheduler();

    CommandRegistrar commands();
    EventRegistrar events();
    IntegrationRegistry integrations();

    ModuleStatus status();
}
```

约束：

- 上下文由 core 构造并通过 `onRegister` 注入；模块不得自行创建。
- 上下文在模块生命周期内保持有效；`onDisable` 之后不得再使用。
- 模块不得持有 `MinecraftServer` 或其他模块的 `ModuleContext`。

## 5. 生命周期契约

### 5.1 启动

1. 发现模块（bundle 内静态清单）。
2. 读取主配置 `config/pi/modules.yml`。
3. 解析 `mode`，检查硬依赖、循环依赖，拓扑排序。
4. 对**所有**模块调用 `onRegister`（含 disabled / standby / 依赖缺失）。
   - 命令必须在 `onRegister` 中注册；core 保证注册阶段可用。
   - 配置必须在此阶段完成解析与校验。
5. 确定 `ACTIVE`（含降级标记）/ `STANDBY` / `DISABLED`。
6. 对 `ACTIVE` 模块按拓扑顺序调用 `onEnable`。
7. 服务器启动完成后调用 `onServerStarted`。

### 5.2 运行期

- `setMode(id, ON/AUTO/OFF)` 由 `ModuleManager` 执行：
  - `DISABLED/STANDBY -> ACTIVE`：先环境检测，再 `onEnable`。
  - `ACTIVE -> DISABLED/STANDBY`：`onDisable`。
  - `AUTO` 模式重载时重新执行环境检测。
- `onEnable` 失败：best-effort `onDisable`，状态 `FAILED`。
- `onDisable` 异常：记录日志，状态仍按目标转换。

### 5.3 关服

1. 逆序调用 `onServerStopping`。
2. 逆序调用 `onDisable`。
3. 刷新存储队列；状态置 `STOPPED`。

### 5.4 线程

- 所有生命周期回调在主线程执行。
- `onRegister` / `onEnable` 必须快速返回（建议 < 50 ms）；耗时初始化通过异步调度并自行管理就绪状态。
- 不得在生命周期回调中阻塞等待异步任务。

## 6. 注册与开关契约

| 内容 | 注册时机 | 禁用时 |
|---|---|---|
| 命令 | 启动时由 `onRegister` 注册，常驻 | 命令仍存在；执行返回状态原因 |
| 注册表内容（方块/物品） | 无条件注册 | 内容存在但行为关闭 |
| 事件监听器 | `onEnable` 注册 | `onDisable` 注销 |
| 调度任务 | `onEnable` 创建 | `onDisable` 取消 |
| 数据写入 | `onEnable` 打开 | `onDisable` 停止；不删数据 |
| 配置 | `onRegister` 读取 | 保留最后有效值 |

运行期开关矩阵：

| 变更 | 生效 |
|---|---|
| 纯行为模块 on/off | 立即 |
| 待机状态重新判定 | 立即（`/pi reload` 或环境变化检测） |
| 依赖级联禁用 | 立即 |
| 数据库结构/迁移 | 需重启或显式迁移命令 |
| 新增注册表内容 | 需重启 |

## 7. 依赖契约

- 硬依赖不满足：模块 `DISABLED`，`reason` 格式 `missing hard dependency: <id>`。
- 硬依赖处于 `STANDBY`：模块 `STANDBY`，`reason` 格式 `hard dependency standby: <id>`。
- 软依赖不可用：模块仍可 `ACTIVE`，但应通过 `ModuleContext.status().reason()` 或日志表明降级。
- 循环依赖：启动失败，输出完整链路；不得静默跳过。
- 依赖图在 `/pi status` 可查。

## 8. 待机契约

- 待机模块：已 `REGISTERED`，未 `onEnable`。
- 待机原因必须可读且可定位，例如：
  - `online-mode=true`
  - `TAB detected`
  - `OPAC detected`
  - `external economy detected: lightmans`
- `mode = ON` 可强制越过待机；core 必须记录一次 WARN。
- 待机不删除数据、不删除命令、不反注册内容。

### 8.1 降级契约

- 模块保持 `ACTIVE`，但部分子功能关闭；`ModuleStatus.degraded = true` 且 `reason` 非空。
- 典型场景：
  - chat：TAB 存在时 `format=off`，禁言 / 昵称继续。
  - economy：检测到外部经济时使用适配模式，内置虚拟账户关闭。
  - claims：检测到 OPAC / FTB Chunks 时只读外部圈地，自带创建命令关闭。
- 降级不阻止模块命令注册；命令按子功能状态返回提示。
- `/pi status` 必须显示降级原因。
- 降级是 `ACTIVE` 的属性（`degraded=true`），不是独立状态；待机 = 不执行业务（v1 仅 auth 使用）。

## 9. 失败隔离

- core 捕获 `onRegister` / `onEnable` / `onServerStarted` 抛出的 `Exception`，模块置 `FAILED`。
- `FAILED` 模块的依赖方按硬/软依赖规则处理。
- `FAILED` 模块的命令返回 `module failed: <id>`，并提示查看日志。
- 单个模块失败不得阻止服务器启动，不得影响其他模块。
- 不得捕获并吞掉 `Error`（如 OOM）；`Error` 交由服务器处理。

## 10. 版本契约

- 模块通过 `pi.meta`（构建产物）声明 `apiVersion` 范围。
- core 在 `onRegister` 前校验；不兼容时模块 `FAILED`，原因 `incompatible api: requires [...], core [...]`。
- `apiVersion` 破坏性变更必须提升 MAJOR。

## 11. 禁止事项

- 模块之间直接 import 实现类。
- 模块直接打开 JDBC、创建线程池、使用全局静态状态。
- 模块在事件处理器中执行 I/O 或阻塞。
- 模块在 `onDisable` 中删除数据。
- 模块修改其他模块的表或配置。
- 模块在 `onRegister` 中注册事件监听器。

## 12. 验收

1. 依赖循环能被检测并给出链路。
2. 硬依赖关闭时依赖方自动禁用，原因正确。
3. 软依赖缺失时模块可运行并记录降级。
4. 逐模块 `off` 后命令仍可解析并返回禁用原因。
5. `onEnable` / `onDisable` 多次切换后监听器与任务无泄漏。
6. 模块初始化抛异常时服务器仍可启动，其他模块正常。
7. 待机模块在环境变化并重载后可转为 `ACTIVE`。
8. `/pi status` 能完整反映状态、模式与原因。