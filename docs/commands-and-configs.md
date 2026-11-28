# 命令与配置系统

## 命令

前缀 `.`，`CommandManager` 按名字与别名不区分大小写分发；`.help` 列出全部命令。

| 命令 | 别名 | 说明 |
| --- | --- | --- |
| `.help` | `.h`、`.?` | 列出所有命令及其别名 |
| `.bind` | `.b` | 绑定模块按键 |
| `.toggle` | `.t` | 开关模块，输出 `Toggled <name> -> on/off.` |
| `.config` | — | 配置档案：`folder` / `save` / `load` / `list` |
| `.reconnect` | `.rc` | 重连当前服务器 |
| `.language` | `.lang` | 语言 |
| `.proxy` | `.prox` | 代理 |

输入未注册的命令时会提示 `Unknown command .x. Type .help for the list.`，
用法写错时各命令自己打印对应 usage，而不是静默无效。

### `.config`

| 子命令 | 行为 |
| --- | --- |
| `.config folder` | 用资源管理器打开配置目录（路径带引号，避免含空格时开错位置） |
| `.config save <name>` | 写 `configs/<name>.json`，并把它设为后续自动保存的目标 |
| `.config load <name>` | 应用该档案并设为当前档案 |
| `.config list` | 列出全部档案；当前档案以 `§a` 高亮并带 `*` |

`load` 的第二个参数有 Tab 补全。档案名校验：非空、≤64 字符、不含 `/` `\` `..`。

## 配置目录：一个档案 = 一个 JSON

```
<配置根目录>/configs/
├── heypixel.json      # 档案：modules + values 全在里面
└── default.json       # 未手动保存时，退出自动写这个
```

**没有** `modules.cfg` / `values.cfg`。一个档案就是一份自包含 JSON，拷一个文件即可搬走整套设置：

```json
{
  "modules": { "Aura": true, "Sprint": false },
  "values": {
    "KillAura": { "M:Target ESP": "NurikZapen", "B:Attack Player": true, "F:Range": 4.2 },
    "Criticals": { "B:SkipTicks": true }
  }
}
```

value 的 key 带类型码：`B` bool、`F` float、`M` mode（存模式名而非下标，重排模式列表不会错位）、`S` string。
读到不认识的 owner / value / 模式只跳过该条并记 warn，不影响其余条目。

## 落盘策略

- 写入走 `AtomicWrite`：先写同目录 `.tmp`，再原子改名覆盖目标，**不生成 `.bak`**。同名保存两次，磁盘上只留最新内容。
- 启动时读**会话档案** `default.json`，不存在就按默认值起步。
- 退出时只写会话档案 `default.json`（`Nilore.onShutdown` → `ConfigsManager.saveSession()`）。
- `.config save <name>` 是**快照**：只由该命令写入，同名再存就是覆盖；退出游戏不会拿当时的现场状态去覆盖你保存过的档案。
- `.config load <name>` 只应用磁盘上的该文件，不改写任何东西。
- 应用档案时进入「静默应用」模式（`ConfigsManager.beginApplyingConfig`），避免逐模块触发开关事件刷一串提示。

## 与旧实现/参考实现的差异

- 参考实现同时有 `modules.cfg` + `values.cfg`（运行期状态）和 `saved_configs/*.json`（档案）两套；本版按需求合并为**单一目录 + 单一 JSON 档案**，`saved_configs` 已移除。
- 原先 `files/impl/ModuleFile`、`ValueFile` 写客户端根目录的 `modules.cfg` / `values.cfg`，与配置系统是同一份状态的两套写入方，已删除。
- `.config` 旧版本只打开目录且带 `.conf` 别名；现在 `.conf` 已移除，`.config` 是四个子命令的入口。
