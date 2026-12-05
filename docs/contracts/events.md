# 事件契约

- 版本：v0.1
- 状态：Draft

## 1. 通用规则

- 所有事件在 NeoForge 事件总线（`NeoForge.EVENT_BUS`）上发布，仅在服务端主线程分发。
- 事件类位于 `dev.pi.api.event`。
- 监听器不得抛异常；core 会捕获并记录，但视为契约违约。
- 监听器必须短小；耗时操作转 `Scheduler.async`。
- 可取消事件：任一监听器取消后，后续监听器仍会被调用（NeoForge 语义），业务方必须在执行前检查 `isCanceled()`。
- 不保证监听器顺序，除显式 `EventPriority` 外不得依赖顺序。
- 事件仅用于通知与拦截，不用于模块间的主流程调用（主流程走 core 服务接口）。

## 2. 模块生命周期事件

```java
package dev.pi.api.event;

public final class PiModuleStateChangedEvent extends Event {

    private final String moduleId;
    private final ModuleMode mode;
    private final ModuleState oldState;
    private final ModuleState newState;
    private final String reason;

    // getters ...
}
```

- 不可取消。
- 触发时机：状态机每次转换后。
- 用途：状态面板、诊断、第三方集成。

## 3. 经济事件

```java
package dev.pi.api.event;

public class PiEconomyPreTransactionEvent extends Event implements ICancellableEvent {

    UUID from;            // 可为 null（系统发放）
    UUID to;              // 可为 null（系统回收）
    long amount;          // 最小单位
    String reason;
    String reference;
    String moduleId;
    String providerId;

    // getters + setCanceled / isCanceled
}
```

```java
public final class PiEconomyPostTransactionEvent extends Event {

    UUID from;
    UUID to;
    long amount;
    String reason;
    String reference;
    String moduleId;
    String providerId;
    Status status;        // SUCCESS / INSUFFICIENT_FUNDS / ...
    long fromBalanceAfter;
    long toBalanceAfter;

    // getters
}
```

契约：

- Pre 在主线程、变更前触发；取消即中止，返回 `REJECTED`。
- Post 在变更完成后触发；不可取消。
- 失败也应触发 Post（`status != SUCCESS`），便于审计与统计。
- 监听器不得在此事件中再次发起经济变更（防递归）；core 对同一次调用链做重入保护。

## 4. 领地事件

```java
package dev.pi.api.event;

public class PiClaimActionEvent extends Event implements ICancellableEvent {

    UUID player;
    ClaimAction action;
    String world;
    BlockPos pos;
    ClaimInfo claim;

    // getters + setCanceled / isCanceled
}
```

- 在主线程、动作执行前触发。
- 取消即拒绝该动作。
- 在 claims 模块 ACTIVE（含 OPAC / FTB Chunks 适配模式）时触发，由本模块基于 `ClaimProvider` 做判断。
- 监听器不得修改区块数据。

## 5. 聊天事件

```java
package dev.pi.api.event;

public class PiChatFormatEvent extends Event implements ICancellableEvent {

    UUID player;
    String channel;        // v1 固定 "global"
    String format;         // 可修改；含 %...% 占位符
    String message;        // 原始消息，只读
    String rendered;       // 最终文本，可修改；core 在格式解析后回填

    // getters + setFormat / setRendered / setCanceled
}
```

- 在主线程、消息广播前触发。
- 取消即不广播（可用于禁言、过滤）。
- chat 格式子功能关闭（TAB 存在）时不触发；此时由外部系统接管格式。

## 6. 菜单事件

```java
package dev.pi.api.event;

public class PiMenuOpenEvent extends Event implements ICancellableEvent {

    UUID player;
    String menuId;
    String source;        // command | item | api

    // getters + setCanceled
}
```

- 在主线程、菜单构建前触发。
- 取消即不打开。

## 7. 审计事件

```java
public final class PiAuditRecordEvent extends Event {

    long recordId;        // 尚未落盘时为 -1
    long timestamp;
    String action;
    UUID player;
    String world;
    int x, y, z;
    String targetId;
    String source;

    // getters
}
```

- 在记录进入异步队列时触发，不可取消。
- 监听器不得执行阻塞 I/O。

## 8. 认证事件

```java
public final class PiAuthLoginEvent extends Event {

    UUID player;
    String username;
    boolean success;
    String reason;        // SUCCESS / WRONG_PASSWORD / LOCKED / ...
    String ip;

    // getters
}
```

- 登录尝试完成后触发（成功与失败都触发）。
- 不得包含密码或哈希。
- 不可取消。

## 9. 世界事件

定义与完整语义见 [worlds.md](worlds.md) §10：

```java
package dev.pi.api.event;

public final class PiWorldActionEvent extends Event implements ICancellableEvent {
    UUID actor;          // 可为 null
    Action action;       // CREATE / DELETE / LOAD / UNLOAD / TELEPORT
    String world;        // 维度 key
    String backend;      // runtime | pool
}

public final class PiWorldRuleChangeEvent extends Event implements ICancellableEvent {
    String world;
    String rule;
    String oldValue;
    String newValue;
    UUID actor;
}
```

- 主线程、动作执行前触发；取消即拒绝。
- 全局规则传播不触发 `PiWorldRuleChangeEvent`。

## 10. 版本与扩展

- 新增事件属于 MINOR 变更；修改既有事件字段属于 MAJOR 变更。
- 第三方模组可监听上述事件；v1 不承诺事件以外的扩展点。
- 事件类不得持有可变集合的外部引用（复制防御）。