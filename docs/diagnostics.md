# 默认检查：像拼写检查一样可信

内置的三类检查——**引用完整性（UY040/UY041）、死路物品（UY042）、循环依赖（UY043）**——
默认开启、挂在具体的 YAML 行列上、编辑器和游戏内用同一套判定。

这份文档记录它们的边界：什么时候会报、怎么保证不误报、延迟预算是多少、以及
"离线报的"和"进游戏报的"为什么一致。

## 什么时候生效

| 检查 | 输入 | 何时有 |
| --- | --- | --- |
| 引用完整性 | 注册表快照 `config/uniyaml/registry.json` | 启动过一次服务端之后 |
| 死路物品 | 配方基线 `config/uniyaml/recipes.json` + 脚本里的 `recipe_remove` | 同上 |
| 循环依赖 | 配方基线 + 脚本里新增的 `recipes` | 同上 |

没有快照时不报——**宁可沉默，也不猜**。命令行的快照自动按路径发现：

```
config/uniyaml/scripts/...  →  自动加载同级的 registry.json / recipes.json / contracts/
```

也就是说，玩家在实例目录里执行 `.\tools\lint.ps1`（或编辑器里的 LSP）不需要记任何参数。

## 四条防误报规则

1. **脚本里声明的 id 视为已知**（`DeclaredIds`）：同一次编译里 `items:` / `blocks:` /
   `tags:` / `datapack:` 写到的 id，不会被当成"不存在的引用"。
   编辑器会扫描整个脚本目录，并把当前文档**未保存**的内容并进来。
2. **`#tag` 按标签检查**：`ingredients: ["#c:ingots"]` 查的是标签，不会被当成物品 id。
3. **只报"新增造成的环"**：基线里已经存在的环不再重复报——否则每加一条无关配方都会
   把旧环翻出来，变成噪声。
4. **删除但有替代来源不报**：`recipe_remove` 之后，如果新脚本里还有别的配方产出该物品，
   UY042 不出现。
5. **BOM 不算内容**：Windows 记事本默认写 UTF-8 BOM，读取时剥掉，
   不会出现 `未知指令 \uFEFFitems`。
6. **措辞不甩锅**：快照里没有 ≠ 一定拼错。提示里明确写"快照来自上次启动，
   刚声明的物品/刚装的模组重启后才会出现"。

## 延迟预算

编辑器路径的预算是 **p95 < 100 ms**（`tools/latency.ps1`，真实 1290 条基线）：

```
recipes=10  · didOpen 53 ms · didChange min 5 ms · median 7 ms · p95 12 ms · max 12 ms
recipes=200 · didOpen 31 ms · didChange min 15 ms · median 20 ms · p95 29 ms · max 29 ms
budget (p95 < 100 ms): OK
```

做法：LSP 每次发布前只做"设置声明 id + 编译当前文档 + 拓扑分析"；
`registry.json` / `recipes.json` / `contracts/` 按 mtime 缓存，变了才重读。
脚本目录的声明 id 只在启动和保存时重扫。

## 编译器 == 游戏内

两边调用的是同一套 core：`ScriptCompiler` → `RecipeValidator`（含引用检查）→
`DatapackEmitter` → `TopologyAnalyzer`。差异只在**输入**，而输入现在被对齐：

| 输入 | 游戏内 | 命令行 | 编辑器 |
| --- | --- | --- | --- |
| 注册表快照 | 启动时导出 | 自动加载 | 自动加载（mtime） |
| 配方基线 | 上次启动导出 | 自动加载 | 自动加载（mtime） |
| 声明 id | 重载前扫描 | 编译前扫描 | 启动/保存扫描 + 当前文档 |
| 契约 | `contracts/` | 自动加载 | 自动加载 |

用同一份语料（`examples/parity/`）实测：真机日志与 `lint.ps1` 输出**逐条相同**
（`UY040 bad.yaml:4:19`、`UY003 bad.yaml:7:5`、`UY043 cycle.yaml:2:3`、`UY063 declared.yaml:1:1`）。

**仍然只在运行时出现的诊断**（不属于编译器，不该在编辑器里出现）：

| 码 | 原因 |
| --- | --- |
| `UY029` | 物品/方块定义与启动时不一致（要知道上次注册了什么） |
| `UY090` | 数据包 JSON 形状不对（advancement 缺 criteria、loot_table 缺 pools、tags 缺 values 等） |
| `UY092` | 标签里的物品/方块/流体不在注册表快照里 |
| `UY093` | 引用的附魔/属性/进度/函数/战利品表不在 universe.json 快照里 |
| `UY100` | 进度 id / title / icon / parent 不合法 |
| `UY101` | 进度定义必须是映射 |
| `UY102` | 进度 criteria 缺失或 trigger 不合法 |
| `UY103` | 进度 rewards 字段不合法 |
| `UY064` | worldgen 改了要重启（要知道启动时加载了什么） |
| `UY010` | 指令执行失败（要有真实事件/服务端） |

## 怎么回归

```powershell
.\tools\lint.ps1 --diag-check      # 7 项：BOM、声明 id、定位精度、新旧环、UY042 替代来源
.\tools\lint.ps1 --refs            # 引用检查的单元自检
.\tools\lsp-ref-check.ps1          # 编辑器里：未知物品报、声明的不报、位置在值上
.\tools\latency.ps1                # p95 < 100ms 预算
```

真机一致性用 `examples/parity/` 语料：把它放进 `config/uniyaml/scripts/` 启动一次服务端，
对比日志里的 `UY0xx` 与同目录 `lint.ps1` 的输出。
| `UY110` | include / extends 文件不存在或读不了 |
| `UY111` | include 循环引用 |
| `UY112` | include / extends 超过 32 层 |
| `UY113` | 文件变量未定义且没有默认值（`vars.x` / `pvar.x` 与 `on:` 里的运行时模板不算） |
| `UY114` | extends 循环引用 |
| `UY115` | `extends` 值不是路径/路径列表 |
| `UY116` | `vars` 不是映射 |