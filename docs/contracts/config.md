# 配置契约

- 版本：v0.1
- 格式：YAML 1.2（UTF-8，`.yml`）
- 状态：Draft

## 1. 文件布局

```
config/pi/
├── modules.yml            # 主配置：模块模式、命令别名、语言
├── permissions.yml        # 权限提供者与内置显示组（前缀/后缀/称号）
├── lang/                  # 可选语言覆盖：<lang>.yml（如 zh_cn.yml / en_us.yml）
├── audit.yml
├── placeholders.yml
├── menus.yml
├── menus/                 # 每个菜单一个文件
│   ├── main.yml
│   └── shop.yml
├── chat.yml
├── economy.yml
├── shop.yml
├── claims.yml
├── tools.yml
├── worlds.yml
└── auth.yml
```

- 所有文件由 core 的配置服务加载；模块不自行读文件。
- 首次启动按 `modules.yml` 的 `language` 从 `assets/pi/defaults/<lang>/` 生成带注释的默认文件；已存在的文件不覆盖。
- 文件缺失：使用内置默认值并生成文件。
- 文件为空：按默认值处理。

## 2. 主配置 `modules.yml`

```yaml
version: 1

modules:
  audit: auto
  placeholders: auto
  menus: auto
  chat: auto
  economy: auto
  claims: auto
  tools: auto
  auth: auto

commands:
  aliases: true          # 注册 /home /tpa /co 等常用别名
  allow_conflicts: false # 别名冲突时是否强制注册

language: zh_cn          # zh_cn | en_us
debug: false
```

字段契约：

| 字段 | 类型 | 默认 | 说明 |
|---|---|---|---|
| `version` | int | 1 | 配置结构版本；不匹配时执行迁移或提示 |
| `modules.<id>` | enum | `auto` | `on` / `auto` / `off` |
| `commands.aliases` | bool | true | 是否注册常用别名 |
| `commands.allow_conflicts` | bool | false | 冲突时是否仍注册 |
| `language` | string | `zh_cn` | 消息语言；缺失语言回退 `en_us` |
| `debug` | bool | false | 调试日志 |

未知模块 id：WARN，忽略。

## 3. 模块配置

每个模块一个文件，具体字段见 [modules.md](modules.md)。通用规则：

- 所有键使用 `snake_case`。
- 数值范围在加载时校验；越界回退默认值并 WARN。
- 未知键：WARN，保留但不使用。
- 枚举值大小写不敏感。
- 注释使用 `#`。

### 3.1 `audit.yml` 概要

```yaml
storage:
  type: sqlite            # sqlite | mysql
  mysql:
    host: 127.0.0.1
    port: 3306
    database: pi
    username: pi
    password: ""          # 建议用环境变量覆盖
retention_days: 30
log:
  blocks: true
  containers: true
  commands: true
  sessions: false
rollback:
  max_blocks_per_operation: 100000
  require_confirmation: true
```

### 3.2 `economy.yml` 概要

```yaml
provider: auto            # auto | virtual | lightmans | impactor
mirror_transactions: true
currency:
  id: virtual
  name: 金币
  symbol: "G"
  decimals: 2
starting_balance: 100     # 最小单位；decimals=2 时为 1.00
max_balance: 9223372036854775807
allow_negative: false
pay:
  min: 1
  max: 1000000
```

### 3.3 其他模块

`placeholders.yml`、`menus.yml`、`chat.yml`、`claims.yml`、`tools.yml`、`auth.yml` 的完整字段与默认值见 [modules.md](modules.md)；`worlds.yml`（当前仅每世界规则覆盖）见 [worlds.md](worlds.md)。

`commands.yml` 的 `help`：

```yaml
help:
  override_vanilla: true   # true=接管 /help；false=保留原版并使用 /pihelp
  page_size: 8
```

## 4. 加载与校验

顺序：

1. 读取 `modules.yml`。
2. 读取每个模块配置。
3. 校验类型、范围、枚举。
4. 构造不可变配置快照，交给模块。

错误处理：

| 场景 | 行为 |
|---|---|
| 主配置语法错误 | 全部按默认 `auto` 启动；ERROR 日志；不覆盖原文件 |
| 主配置未知模块 | WARN，忽略该键 |
| 模块配置语法错误 | 该模块 `FAILED`，原因 `invalid config: <file>`；其他模块正常 |
| 模块配置类型/范围错误 | 该字段回退默认值 + WARN；模块继续 |
| 缺失必需字段 | 使用默认值 + INFO |
| 未知字段 | WARN，保留 |
| 枚举非法 | 回退默认值 + WARN |

契约：

- 配置快照不可变；模块不得在运行期修改配置对象。
- 配置对象在 `onRegister` 前可用。
- 密码、token 等敏感值不得写入日志；`debug` 也不得输出。

## 5. 重载

`/pi reload`：

1. 重新读取全部文件并校验。
2. 构建新快照；配置文件解析失败时保留旧快照。
3. 对模块重新执行环境检测与模式应用。
4. 对处于 `ACTIVE` 的模块调用 `reloadConfig()`，运行期可应用项立即生效。

| 变更 | 生效 |
|---|---|
| 模块模式 on/auto/off | 立即 |
| audit 日志开关 / page_size / batch_limit / 保留期 | 立即；保留期变更会重建清理任务 |
| commands 家/传送/TPA/RTP 开关、预热、冷却、上限 | 立即；重载会取消进行中的蓄力并重置命令冷却 |
| menus 配置与菜单文件（含菜单物品 `menu_item`） | 立即（重载后新打开的菜单与菜单物品设置生效，已打开 GUI 与已发放旧物品保持旧内容） |
| economy 货币/初始余额/上限/转账限额 | 立即；内置服务原子替换，余额与流水不重置 |
| economy provider 切换 | 以模块启用时的环境检测为准；切换 provider 建议 `off → on` |
| chat 格式/昵称/禁言/欢迎语/TAB 检测 | 立即 |
| tools MOTD/维护/礼包定义/开关（含 `auto_give`） | 立即（MOTD 重新应用，礼包冷却与一次性领取记录保留；`auto_give` 对未领取玩家在下次登录生效） |
| placeholders 缓存/递归/长度/unknown | 立即；清空占位符缓存并重新注册 |
| 语言 | 立即（新消息） |
| 数据库类型/连接 | 需重启 |
| 表结构/迁移 | 需重启或显式迁移 |
| `server.properties`（含原生 MOTD/端口等） | 需重启 |

契约：

- 重载不删除数据、不重置余额、不重建注册表。
- 模块级应用失败只记录 ERROR 并保留该模块当前状态，不影响其他模块。
- 已打开容器/菜单不主动关闭；新内容在下一次打开时生效。
- 配置快照在单次重载内对模块一致；模块可通过 `reloadConfig` 读取新快照。

## 6. 环境变量覆盖

敏感值支持 `${ENV_NAME}` 形式（如数据库密码、Webhook token）：

```yaml
password: "${PI_DB_PASSWORD}"
```

- 未定义的环境变量：该字段视为缺失（回退默认/空），WARN，不输出变量名以外的内容。
- 解析发生在 YAML 加载后、校验前。

## 7. 验收

1. 首次启动生成全部默认文件，均可直接启动。
2. 语法错误按上表处理，不导致服务器崩溃。
3. 未知字段/模块只 WARN。
4. `/pi reload` 原子生效；失败保留旧配置。
5. 敏感值不出现在日志中。
6. 模块配置错误只影响该模块。