# 语言服务器能力

UniYAML 的 LSP 是一个独立的 Java 进程（mod jar 里带 `com.uniyaml.lsp.LspMain`），
VS Code 扩展只做 JSON-RPC 桥接。

## 能力清单

| 能力 | 说明 |
| --- | --- |
| 诊断 | UY 系列，带精确行列和 Quick Fix |
| 补全 | 路径分派：指令 / 类型 / 字段 / 物品 / 标签 / 流体 / 事件 / 动作 / 标签种类与成员 / 战利品表 / 客户端资源 |

### 补全的上下文模型（与成熟 LSP 一致）

补全不是"拿当前行做正则"，而是 **位置 → AST 节点 → 祖先键路径 → 槽位**：

```
CompletionContext.resolve(doc, line, ch)
  → Ctx(path=["on","*","do","give","item"], slot=VALUE, key="item",
        directive="on", flow=false, parsed=false)
```

- 文档能解析时用 `YamlReader` 的 AST（`keySpan` / 值 span / 序列项）逐层下钻；
- 写到一半的非法 YAML（`type: minecraft:`、`{item: `）AST 会整体失败，
  于是按**缩进重建祖先路径**，仍然带指令与槽位——这是成熟 LSP 的"tolerant parse"等价物；
- 键识别支持键里带冒号（`c:ingots:`、`uniyaml:a:`）和 flow 一行两键（`give: {item: `）；
- 分派按**路径形状**而不是固定下标，所以 block / flow、多一层少一层都能对上。

| 上下文 | 给什么 |
| --- | --- |
| 顶层键 | 指令（已写的会过滤掉） |
| `recipes:` 下一层 | 配方 id / 可填空模板 |
| `recipes/<id>/type` 值 | 配方类型（内置 23 + 契约） |
| `recipes/<id>` 键 | 该类型的字段 |
| `datapack:` | 原样透传 JSON：只给路径键与引用（物品/附魔/战利品表），**不给配方语义** |
| `on:` | 绑定键 → 事件名 → 动作名 → 动作字段 → 字段值（`give.item` 物品、`set_block.block` 方块） |
| `on: … when:` | 按当前事件的属性（`player.` / `event.` / `level.`）补全表达式 |
| `tags:` | 种类 → 已有标签 id → `add`/`replace` → 成员（`#` 切标签） |
| `loot:` | 目标表 → 条目字段 → drops 内的掉落字段 / 物品 / 标签 |
| `recipes_patch:` / `recipe_remove:` | match 筛选器（type/id/output/input/mod）→ from/to 物品 |
| `items:` / `blocks:` | 15 个物品字段 / 12 个方块字段 + 枚举（rarity/tool/tier、sound/block_type/model_type） |
| `advancement:` | 12 个字段、icon→物品、frame→task/goal/challenge、parent→已导出进度 |
| `worldgen:` | ore → 8 个矿石字段，block→方块、biomes→生物群系 |
| `assert:` | 4 个固定谓词 + 参数（物品 / 语言 / bool） |
| `generate:` | for_each(items/tag) → as → 载荷指令 |
| `topology:` / `debug:` | 字段来自 `Directive.fields`，枚举值按字段给 |

回归保护：[tools/lsp-context-probe.js](../tools/lsp-context-probe.js) 用 27 个位置 + 27 条断言覆盖以上上下文，
改补全先跑它。旧的行/缩进启发式仍在，但只作为"路径认不出来"时的兜底。

| Hover | 指令、字段、类型说明 |
| 跳转定义 | 脚本内声明的 id 跳回声明处 |
| 语义高亮 | 基于 YAML AST：键、字符串 id、数字、type 值 |
| Code Action | 拼写纠正、补必填字段、去自循环等 |
| Document Symbol | Outline：指令 → 条目 → 字段 |
| Folding Range | 按 YAML 节点折叠 |
| Document Highlight | 同 id / 同键高亮 |
| References | 在 `config/uniyaml/scripts` 下找同一个 id |
| Rename | 只允许非 `minecraft:` 命名空间，避免改坏原版引用 |
| Include/Var 补全 | `${` / `{{` 补变量；`!include` / `extends:` 补文件路径 |
| Include/Var 悬停 | 变量值、include 解析后的绝对路径 |
| Include/Var 定义 | 跳到 `vars:` 声明；include 跳到目标文件 |
| Document Link | include / extends 路径可点击（含 `key: !include` 形式） |
| Workspace Symbol | 跨脚本搜索配方/物品/进度，前缀匹配优先 |
| 工作区 id 跳转 | 配方/物品/方块/进度/战利品表/标签 id 跳到声明 |
| 全工作区诊断 | 启动时扫描 `config/uniyaml/scripts`，未打开文件也报诊断；保存后刷新 |
| UY113 Quick Fix | 自动在 `vars:` 里补变量定义 |
| Inlay Hint | `${VAR}` 显示变量值；`!include`/`extends` 显示解析后的文件名或“缺失” |
| Code Lens | 配方“查看配方 JSON”；物品/方块/进度/战利品/标签“复制 id” |
| Selection Range | 扩展选择：词 → 行 → 同缩进块 → 全文 |
| 语义 References | id 声明 + 使用处；跳过注释行 |
| Prepare Rename | 先校验 id 与范围，再弹重命名框；`#tag` 必须保持 `#` |
| Include Outline | Outline 里显示 `!include` / `extends` 入口 |
| 注释折叠 | 连续 `#` 注释块单独折叠 |
| 格式化 | 缩进归一为 2 空格；块标量随外层；行内注释至少两空格；flow 不重排；长行不强行换行 |
| Rename 冲突 | 目标 id 已存在时拒绝重命名 |
| Pull Diagnostics | 服务端 full report；客户端保存时主动拉取并写入诊断集合 |
| 变量 Rename | `${VAR}` / `{{ VAR }}` 与 `vars:` 声明一起改 |

## 参考

导航/重构这部分参考了 [Spyglass](https://github.com/SpyglassMC/Spyglass) 的
Minecraft 数据包 IntelliSense 思路（实时诊断、补全、语义着色、代码导航、重构），
以及早期的 [datapack-language-server](https://github.com/SPGoding/datapack-language-server)。

没有照搬它们的数据包目录假设：UniYAML 的脚本是单一 YAML DSL，
所以符号/折叠/引用都直接基于 `YamlNode` 树和 `config/uniyaml/scripts` 目录。

## Java 定位

扩展启动 LSP 前按以下顺序找 Java：

1. 设置 `uniyaml.javaPath`；
2. `JAVA_HOME/bin/java`；
3. 进程 `PATH` / `where java`；
4. 常见 JDK 安装目录；
5. 盘符根目录浅扫（如 `E:\jdk-21\...`）。

都找不到时弹文件选择框，选中的路径会写回设置。这样从桌面图标启动、
没有继承 PATH/JAVA_HOME 的 VS Code 也能跑。

## 物品图标 QuickPick

VS Code 的补全列表 `CompletionItem` 没有图片字段；要做 ProbeJS 那种行内贴图，走原生 QuickPick：

- 客户端启动时把本机物品/方块贴图导出到 `config/uniyaml/icons/<ns>/<item|block>/<path>.png`；
- 命令 `uniyaml.pickItem`（快捷键 `Ctrl+Alt+I`）打开原生 QuickPick；
- 每项带 `iconPath`、中文名、id，支持输入过滤；
- 选中后插入当前光标/替换选区；
- 贴图只写本地，不随 jar 分发。

这不是 LSP 补全列表，但完全是 VS Code 原生 UI，没有额外客户端。
## 编辑器行内物品图标

`uniyaml.inlineItemIcons`（默认 `true`）会在 YAML 字段里的物品/方块 id 前直接绘制 16×16 本地贴图：

```yaml
- item: 🪨 minecraft:cobblestone
- id:   🪨 minecraft:gravel
```

- 范围来自 `uniyaml/itemIcons`（AST/正则扫描 + 注册表校验）；
- 图标来自 `config/uniyaml/icons`；
- 客户端只把本机贴图写到本地，不随包分发；
- 关闭设置即可恢复纯文本。
## 配方信息提示

配方 key 上有一层轻量提示，不抢诊断：

- 蓝色 Information 波浪线（`UY200`）；
- 消息只写类型、显示名、字段数：
  ```
  `create:crushing` · Create 粉碎 · 4 字段
  ```
- Hover 卡片补充：
  - 字段列表；
  - 必填字段；
  - 第一条基线配方作为示例。

设计原则：

- 不在信息里重复整张契约；
- 不把“影响分析”混进这层提示；
- 蓝色是 Information，不是警告/错误；
- 用户关闭 `diagnostics` 时不会影响 Hover。