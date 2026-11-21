# 快照：编辑器要什么、怎么来、不启动游戏能拿到多少

LSP 的补全与引用检查不是靠"猜 API"，而是靠一份**注册表快照**。这份文档讲清三件事：
快照里有什么、怎么生成、以及**完全不启动游戏**时能拿到多少。

## 一、需要哪些快照

| 文件 | 内容 | 谁在用 |
| --- | --- | --- |
| `config/uniyaml/registry.json` | 物品 / 方块 / 流体 id、物品/方块标签及成员 | 物品补全、`UY040`/`UY041` 引用检查、`UY092`、`for_each.tag` |
| `config/uniyaml/names.en_us.json` / `names.zh_cn.json` | 物品/方块显示名 | 中文/拼音补全、hover 里的名字 |
| `config/uniyaml/universe.json` | 动态注册表 id（附魔、生物群系、结构、伤害类型…）+ 战利品表 | `UY093`、`attribute:` / `biome:` 等补全 |
| `config/uniyaml/recipes.json` | 全量配方 id / type / 输入 / 输出 | `UY042`/`UY043` 拓扑、物品用途悬停、删除影响分析 |
| `config/uniyaml/contracts/` | 各配方类型的字段契约（codec 实测） | 模组配方字段补全与校验（`UY020`/`UY038`/`UY048`） |
| `config/uniyaml/client.json` | 客户端贴图索引 | 行内图标、QuickPick 图标 |

## 二、三种来源

### 1. 运行时导出（最全，需要启动一次游戏）

服务端启动后由 `RegistryDump` / `UniverseDump` / `NameDump` / `RecipeDump` 写出，
`/uniyaml probe all` 再补上契约。**契约只能这样来**——它靠真实 codec 判定。

### 2. 零启动扫描（新，3–4 秒，不运行游戏）

```powershell
.\tools\lint.ps1 --scan <实例目录>
.\tools\lint.ps1 --scan <实例目录> --vanilla <原版 jar> --scan-out <输出目录>
```

只读实例里的 jar（`mods/*.jar` + `versions/<v>/<v>.jar`），从静态资源里提取：

| 来源 | 得到 |
| --- | --- |
| `assets/<ns>/models/item/*.json` | 物品 id |
| `assets/<ns>/blockstates/*.json` | 方块 id |
| `assets/<ns>/lang/en_us.json`、`zh_cn.json` | 显示名（只保留真实存在的 id） |
| `data/<ns>/tags/item|items/*.json` | 物品标签 + 成员（嵌套标签会展开） |
| `data/<ns>/tags/block|blocks/*.json` | 方块标签 + 成员 |
| `data/<ns>/enchantment|damage_type|dimension/*.json` | universe 里的对应注册表 |
| `data/<ns>/worldgen/biome|structure/*.json` | 生物群系 / 结构 |

在 63 模组的实例上实测（对比运行过游戏的 `registry.json`）：

| | 运行时有 | 扫描到 | 召回 | 精确 |
| --- | ---: | ---: | ---: | ---: |
| 物品 | 9999 | 11866 | **99.4%** | 83.8% |
| 方块 | 6465 | 6510 | **99.6%** | 98.9% |
| 物品标签 | 1614 | 1437 | 89% | 100% |
| 方块标签 | 815 | 632 | 77.5% | 100% |
| 扫描耗时 | — | — | 64 个 jar / **3.5 s** | — |

物品"多出来"的 16% 是模组 jar 里存在、但运行时没有注册的模型（残稿/共用贴图），
它们只会让引用检查少报一次，不会报错到用户头上。

**不会覆盖真实快照**：`--scan` 默认写到实例的 `config/uniyaml`，但如果那里已经有一份
跑过游戏导出的快照（按 `universe.json` 的 `meta.loader` 判断），会拒绝并提示改用 `--scan-out`。

### 3. 数据生成启动（`runData`，中间态，尚未接入）

NeoForge 的 `data` 启动目标会加载 ModLauncher + 全部模组，但不建世界、不渲染。
它拿得到**代码侧注册表**（属性、状态效果、音效这些 jar 里没有的），
理论上也能在 `GatherDataEvent` 里跑契约探测——这是"只跑游戏底层"的那一层，
比完整开服快、比静态扫描全。目前**没有**接入，属于发布后的增强项。

## 三、不启动游戏时，LSP 到底差多少（实测）

同一份脚本，三种快照状态（`node tools/lsp-cold-check.js`）：

```
            cold        scan        warm
诊断码      UY020,UY004,UY200  UY020,UY040,UY004,UY200  UY038,UY040,UY004,UY200
指令补全    15 项       15 项       15 项
物品补全    0 项        60 项       60 项
类型悬停    无          无          有
UY020      有          有          无
UY038      无          无          有
UY040      无          有          有
```

- **scan 与 warm 的差别只剩两处**：模组配方类型的契约（`UY038`、字段补全、类型悬停）
  与拓扑影响（`UY042`/`UY043`，需要真实配方基线）。
- 也就是说：**物品/方块/标签补全与引用检查（用户最常见的两类）完全由零启动扫描覆盖**；
  剩下的需要一次真实启动。

## 四、结论与建议

| 方案 | 耗时 | 覆盖 | 什么时候用 |
| --- | --- | --- | --- |
| 零启动扫描 | 3–4 s | 物品/方块/标签/名字/引用/universe 大部分 | 装好整合包、还没进游戏时**先跑它** |
| 启动一次服务端 | 30–60 s | + 配方基线 + 契约 + 代码侧注册表 | 需要模组配方校验/拓扑分析时 |
| `runData`（未接入） | 待测 | 代码侧注册表 + 可能的契约 | 发布后增强 |

推荐的产品行为：**首次安装后自动跑一次扫描**（3 秒，无感），进过一次游戏后再用运行时导出覆盖。
这样"没启动游戏"不再等于"编辑器瞎猜"，也不需要用户先开一次服。
