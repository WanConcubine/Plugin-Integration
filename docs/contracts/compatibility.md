# 兼容性与支持范围

- 版本：v0.1
- 状态：Draft

## 1. 运行环境

| 项 | 要求 |
|---|---|
| Minecraft | 1.21.1 |
| NeoForge | 21.1.x（以实测补丁版本为准，启动日志记录） |
| Java | 21 |
| 侧 | 服务端必需；客户端可选（无渲染功能，单人/局域网可用） |
| 内存 | 建议 ≥ 2 GB 堆；审计规模大时按需增加 |

## 2. 标识

- Mod id：`pi`（工作名；发布前核查唯一性，必要时改为 `pisuite`）。
- 命令根：`/pi`。
- 配置目录：`config/pi/`。
- 数据目录：`world/pi/`。

## 3. 已验证 / 计划验证的模组

| 模组 | 许可证 | 交互 | 验证状态 |
|---|---|---|---|
| LuckPerms（NeoForge） | MIT | 权限、前缀、后缀 | 已实现桥接（待实机验证） |
| Open Parties and Claims | LGPL-3.0 | 圈地只读 | 计划 |
| Lightman's Currency | Apache-2.0 | 经济适配 | 计划 |
| Impactor | MIT | 经济 API | 计划 |
| TAB | Apache-2.0 | 聊天格式让位 | 计划 |
| KubeJS | LGPL-3.0 | 可选扩展 | 计划（实验） |
| FTB Essentials | ARR | 命令别名冲突让位 | 计划 |
| FTB Chunks | ARR | 圈地只读（反射） | 计划（软兼容） |
| FTB Ranks | ARR | 权限（可选） | 计划（软兼容） |
| FTB Teams / Quests | ARR | 无直接交互 | 仅共存 |
| Mc2Discord | Apache-2.0 | 无直接交互 | 仅共存 |
| Easy NPC | MIT | 无直接交互 | 仅共存 |
| WorldEdit | GPL-3.0 | 运行时可选 | 仅共存 |
| Chunky | GPL-3.0 | 运行时可选 | 仅共存 |
| BlueMap | MIT | 无直接交互 | 仅共存 |
| spark | GPL-3.0 | 运行时可选 | 仅共存 |
| Geyser / Floodgate | MIT / 其他 | 无直接交互 | 仅共存 |
| Simple Voice Chat | 自定义 | 无直接交互 | 仅共存 |

## 4. 已知冲突与缓解

| 冲突 | 表现 | 缓解 |
|---|---|---|
| FTB Essentials 命令别名 | `home` / `warp` / `tpa` / `back` / `rtp` 重复注册 | 检测并让位，保留 `/pi` 完整路径；可关闭别名 |
| 双圈地（OPAC / FTB Chunks） | 两套圈地数据冲突 | 检测到外部圈地时关闭自带圈地，只读外部数据 |
| 双经济（LC / Impactor） | 双记账、余额不一致 | 适配模式只用一个提供者；内置账户不记账 |
| 聊天格式（TAB） | 双重前缀 / 格式错乱 | chat 格式功能关闭，审核功能保留 |
| 其他权限模组 | 权限节点不生效 | 通过 `PermissionService` 适配；未知提供者回退 OP |
| 混合端（Arclight / Cardboard 等） | 未定义行为 | 不支持；不在测试矩阵内 |
| Bukkit 插件 | 无法加载 | 不支持；本项目不是插件加载器 |

## 5. 不支持范围

- Bukkit / Spigot / Paper 插件直接加载。
- 混合端（Bukkit + Forge/NeoForge）。
- 客户端渲染 / GUI 扩展。
- 跨版本协议兼容（ViaVersion 类）；需要时走代理层。
- 离线模式下的 Mojang 正版验证绕过（auth 模块只做自有账号体系）。
- 修改外部模组数据（OPAC / FTB / LC 等）。

## 6. 版本与支持策略

- 只支持 1.21.1 + 对应 NeoForge 21.1.x；不承诺向后移植。
- `apiVersion` semver；模块声明兼容范围。
- 每个 MC 小版本升级需重新跑兼容矩阵（至少：启动、权限、经济、圈地、聊天、审计回滚）。
- 外部模组大版本更新视为「可能破坏兼容」，需重新验证适配器。

## 7. 验收

1. 干净 NeoForge 1.21.1 服务端可启动，无外部依赖。
2. 安装上表模组后按交互说明工作，无类加载错误。
3. 冲突场景按缓解策略处理，日志可定位。
4. 混合端 / Bukkit 插件环境明确拒绝并给出说明。