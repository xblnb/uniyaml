# UniYAML

面向 Minecraft **1.21.1 / NeoForge** 的数据驱动脚本模组，定位参考 KubeJS：用 YAML 描述配方、物品、方块、事件等，改脚本 + `/uniyaml reload` 生效。

## 当前进度

| 部分 | 状态 |
| --- | --- |
| 项目骨架、Gradle 配置、Mixin 声明 | ✅ |
| 编译器核心（位置信息 / 校验 / 错误码 / Schema 生成） | ✅ **已用 javac 实测** |
| 离线 lint CLI | ✅ **已实测，见下方输出** |
| 配方指令（YAML → 数据包 JSON） | ✅ **已实测，`--emit` 产出可校验的 JSON** |
| 数据包直写（YAML ⊃ JSON，含锚点/合并键） | ✅ **回环语义相等 3/3** |
| 物品/方块资产生成 + 跨文件标签聚合 | ✅ **已实测，生成物确定性** |
| 虚拟资源包（`PackResources` + `AddPackFindersEvent`） | ✅ **真实编译通过，索引自检 7/7** |
| 物品/方块真实注册（启动期编译 + DeferredRegister） | ✅ **真实编译通过，注册内容离线可查** |
| 热加载（`/reload` + 立即生效 + 内容哈希防假热载） | ✅ **真实编译通过，哈希不变量自检 9/9** |
| 事件层（`on:` + 条件表达式 + 动作 + dry-run） | ✅ **编译期三层校验，`--events` 可演练** |
| 事件运行时（真实事件 → 条件 → 动作 → 取消） | ✅ **真实编译通过；未接线事件会显式标注** |
| 契约探测（oracle 驱动，A/B/C 分级） | ✅ **模拟 oracle 23/23，真实 codec 适配器已编译** |
| 多加载器架构（平台 SPI + NeoForge 适配） | ✅ 重构完成并编译通过；Fabric/Forge 见 [docs/loaders.md](docs/loaders.md) |
| Fabric 适配（2026-11-14 真机） | ✅ **构建成功 + 服务端启动 + 共享核心层跨加载器运行** |
| Fabric v1：注册 / 数据包 / 配方 / 命令 / 事件 | ✅ **真机 `Loaded 1293 recipes`，Mixin 注入虚拟包** |
| 跨加载器一致性（字节级） | ✅ **两边清单逐字节相同（1602B / 同一 SHA-256）** |
| 模组共存（Create 6.0.10） | ✅ **2819 → 移除 1526 条 Create 配方 → 1293** |
| 契约闭环（生成 → 校验） | ✅ **40 类型 / 103 字段；UY038、UY003 真机生效** |
| 编辑器集成（LSP + VS Code） | ✅ **initialize/didOpen 冒烟通过；诊断进编辑器** |
| YAML 模板（`_templates` + 锚点 + 跨文件） | ✅ **真机 `Loaded 2822`；覆盖/合并已验证** |
| 嵌套形状契约（`x-element-keys`） | ✅ **抓住 `item` vs `id`（UY048）** |
| 断言（`assert:` 固定谓词） | ✅ **真实快照：产物检查/语言检查生效，自检 5/5** |
| 生成器（`generate:` 只做替换） | ✅ **真机 2831（含 7 条标签驱动），自检 4/4** |
| 配方批量改写（`recipes_patch`） | ✅ **真机把 `create:crushing/iron_ore` 输入改成铜矿** |
| 战利品表追加（`loot.modify`，NeoForge GLM） | ✅ **子表 + add_table + 全局清单三份文件** |
| 标签编辑（`tags:` add/remove/replace） | ✅ **remove 基于服务端快照重建整表；真机生成 `data/c/tags/item/gems.json`** |
| 复合方块（7 种） | ✅ **真机注册 7 个；变体表由本地代码生成，自检 12/12** |
| KubeJS 共存 API（只读查询） | ✅ **自检 5/5，示例 `examples/kubejs/coexist.js`** |
| 物品组件（attributes/抗火/不可破坏/光效） | ✅ **真机注册：属性 2 条 + 抗火；自检 3/3** |
| 阶段划分（startup/server + UY063） | ✅ **自检 4/4，示例 `examples/layout/`** |
| LSP 补全/悬停/跳转 | ✅ **真实会话验证 5/5（`tools/lsp-features-check.ps1`）** |
| 阶段清单 `phases.json` | ✅ **重载时写出，CLI `--phases` 可查** |
| DSL 边界（三条线 + 复杂度预算） | ✅ 已文档化 |
| 拓扑工作流（删配方影响 / 循环例外） | ✅ **自检 6/6；UY042 挂到删除行** |
| Fabric 客户端资源 | ✅ **真机：预生成命中缓存，无模型缺失告警** |
| 契约格式作为公开标准（规范 + Schema + 校验） | ✅ **治理自检 14/14**，见 [docs/contracts-spec.md](docs/contracts-spec.md) |
| 一致性用例数据化（第三方可自证兼容） | ✅ **3/3 通过，改坏期望会失败** |
| 增量编译 / 单文件重载 / 耗时回显 | ✅ **已实测（CLI 自检）** |
| MC 侧接入（ScriptManager / 命令 / 事件 / 资源包） | ✅ **真实编译通过**（javac + NFRT 缓存的合并 jar） |
| `./gradlew build` 完整构建 | ✅ **成功**（本地离线仓库 + NeoGradle 7.0.145） |
| 真实服务端运行 | ✅ **1293 条配方（原版 1290 + 生成 3），零异常** |
| 真实客户端运行 | ✅ **模型/方块状态首次加载即命中；仅缺贴图（预期）** |
| 事件运行时 | ✅ **`server.started` 派发与动作执行已验证** |
| 物品/方块属性（食物、工具、耐久、硬度、发光、音效） | ✅ **真机注册日志确认；非法组合编译期报错** |
| 配方移除（id / output / input / type / mod） | ✅ **真机：移除 2 条（原版 + 自生成），剩 1291** |
| 持久变量（跨事件/重载/重启） | ✅ **真机：boots 1 → 2，落盘确认** |
| 文本模板（`${vars.x}` / `${player.name}` / `${pvar.x}`） | ✅ **真机渲染“启动第 1 次”；未知名编译期 UY037** |
| 玩家级变量（按 UUID） | ✅ **自检 15/15；真机确认落盘文件与绑定注册** |
| 战利品表（`loot:` drops / table） | ✅ **自检 14/14；原版 `ReloadableServerRegistries` 校验通过** |
| 世界生成（`worldgen:` 矿石三件套） | ✅ **自检 11/11；启动期预装载，真机注册表装载确认** |
| 跨加载器一致性（含 loot/worldgen） | ✅ **同一脚本集：0 文件差异、同一清单哈希；顺带修了模板共享与模型键顺序** |
| 首次运行脚手架（改一行 → reload） | ✅ **真机：`Loaded 1290 → 1291`；脚手架自带三步注释** |
| 编辑器零配置（jar 自发现 LSP） | ✅ **单 jar：补全/诊断 4/4；扩展不用填 classpath** |
| 默认检查（引用 / 死路 / 循环） | ✅ **编辑器与游戏内同源；声明 id 不误报；UY040 精确到值** |
| 诊断延迟（p95 < 100 ms） | ✅ **10 条配方 12 ms / 200 条 29 ms** |
| 编译器与游戏内一致 | ✅ **`examples/parity` 语料逐条相同（码 + 文件:行:列）** |
| 特殊配方缩写（`assembly` / 模组简写） | ✅ **真机 `create:sequenced_assembly` 装载（2831→2832）；树仪式/溶解室与教程格式对齐** |
| 进度/成就 `advancement:` | ✅ **title/icon/criteria/rewards 生成原版 JSON** |
| 配方模板自动生成（按契约） | ✅ **40/40 模板通过校验；编辑器「补全字段（按契约生成）」同源** |

## 已实现的东西（这一轮）

### 1. 精确到行列的报错

编译链路全程携带 span：`compose()` → 带位置的节点树 → 校验 → 指令。示例（真实输出，`tools/lint.ps1`）：

```
error[UY001]: 未知指令 `lgo`
  --> examples\scripts\broken.yaml:2:1
   |
 2 | lgo:
   | ^^^
  = 提示: 你是不是想写 `log`？
          可用指令: log, debug

error[UY003]: 指令 `debug` 缺少必填字段 `name`
  --> examples\scripts\broken.yaml:5:1
   |
 5 | debug:
   | ^^^^^
  = 提示: 必填字段: name

error[UY004]: 字段 `name` 期望字符串，实际是整数 123
  --> examples\scripts\types.yaml:3:9
   |
 3 |   name: 123
   |         ^^^
  = 提示: 没加引号的值会被 YAML 解析成数字/布尔；要当字符串用就加引号，例如 "123"
```

错误码：`UY001` 未知指令、`UY002` 未知字段、`UY003` 缺必填、`UY004` 类型不符、`UY005` 语法错误、`UY006` 枚举非法、`UY007` 根节点非映射、`UY008` 重复键、`UY009` IO、`UY010` 执行失败、`UY020` 未收录的配方类型、`UY021` 配方 id 非法、`UY023` pattern 不合法、`UY024` 原料/物品堆不合法、`UY025` 数据包路径非法、`UY026` 不支持的值类型、`UY027` 合并键非法。战利品表：`UY070`–`UY074`（id、形状、item/tag、count、选项）；世界生成：`UY064`（改了要重启）、`UY080`–`UY084`（id、结构、ore 字段、height、biomes/step）。

**文件级隔离**：一个文件有错，整份不生效；其余文件照常执行。

### 1.1 默认检查：引用完整性 / 死路物品 / 循环依赖

启动过一次服务端后，`registry.json` 与 `recipes.json` 就是检查的输入；命令行和编辑器
按路径自动发现它们，不需要记参数。

- `UY040` / `UY041`：引用的物品/标签不存在——**位置精确到那个值**，不是整条配方；
- `UY042`：删配方后，物品失去唯一配方来源（还有别的来源就不报）；
- `UY043`：新增配方形成了**新的**环（基线里本来就有的环不重复报）。

防误报是硬约束：脚本里声明的 `items` / `blocks` / `tags` 视为已知（含未保存内容）、
`#tag` 按标签查、BOM 会被剥掉、快照缺失时宁可不报。
延迟预算 p95 < 100 ms（实测 10 条配方 12 ms、200 条 29 ms）。
同一份语料（[examples/parity](examples/parity/README.md)）在真机和 `lint.ps1` 下
诊断逐条相同（码 + 文件:行:列）。细节与回归命令见 [docs/diagnostics.md](docs/diagnostics.md)。

### 2. 单一事实来源的指令定义

`Directive` 一份定义，同时驱动：校验器、JSON Schema、错误提示里的"可用字段"、`/uniyaml status`。加指令只改一处，不会出现"补全提示和实际校验对不上"。

### 3. 离线 lint（不启动游戏）

```powershell
.\tools\lint.ps1                    # 校验 examples\scripts
.\tools\lint.ps1 <路径> [<路径>...]  # 校验指定文件/目录
.\tools\lint.ps1 --schema           # 打印 JSON Schema
```

内部只依赖 `javac` + SnakeYAML，单文件校验在毫秒级，可直接接到编辑器保存钩子或 CI。

### 4. Schema 补全

启动时会在 `config/uniyaml/uniyaml.schema.json` 生成 schema，示例脚本头部带：

```yaml
# yaml-language-server: $schema=../uniyaml.schema.json
```

VSCode / IDEA 的 YAML 插件据此补全指令、字段、枚举值，并标红未知键。

### 5. 增量编译 + 单文件重载

`ScriptCache` 按「mtime + 大小」快路径命中，再按内容哈希兜底；`/uniyaml reload <文件>` 只重编译并执行那一个文件。

自检输出（`tools/lint.ps1 --cache`，21 个示例文件）：

```
第 1 轮 冷启动                      命中 0 · 重编译 21 · 总耗时 761ms · 诊断 10
第 2 轮 无改动                      命中 21 · 重编译 0 · 总耗时 0ms · 诊断 10
第 3 轮 只改 mtime（保存但内容没变）  命中 21 · 重编译 0 · 总耗时 1ms · 诊断 10
第 4 轮 真改一个文件的内容            命中 20 · 重编译 1 · 总耗时 3ms · 诊断 10
```

第 3 轮是关键：格式化工具/编辑器"保存但没改"不会触发重编译。
（诊断数不为 0 是因为 `examples/scripts` 里放着 `broken.yaml` / `syntax.yaml` / `types.yaml`
三个故意写坏的演示文件；自检模式只看自检结论，退出码不受它们影响。）

### 6. 游戏内命令

```
/uniyaml reload            全量重载，回显「生效数 / 重编译数 / 缓存数 / 编译耗时 / 执行耗时」
/uniyaml reload <文件>     只重载一个文件
/uniyaml status            脚本目录、已生效文件、已注册执行器
/uniyaml recipes           当前生成的数据包文件
/uniyaml errors            上次重载的诊断（错误码 + 位置 + 消息）
/uniyaml docs              指令一览
/uniyaml docs <指令>       字段表（类型、必填、说明）
```

`docs` 直接读 `Directive` 定义，新增指令无需再写文档。

### 7. 配方：YAML → 数据包 JSON

`recipes:` 下的键是配方 id，值是配方体。字段名取自本机反编译的 1.21.1 源码（`ShapedRecipe` / `ShapedRecipePattern` / `ItemStack.STRICT_CODEC` / `SmithingTransformRecipe` 等），不是猜的。

```yaml
recipes:
  uniyaml:ruby_block:
    type: minecraft:crafting_shaped
    pattern: ["RRR", "RRR", "RRR"]
    key: {R: uniyaml:ruby}
    result: {item: uniyaml:ruby_block, count: 1}
    category: building
```

生成 `data/uniyaml/recipe/ruby_block.json`：

```json
{
  "type": "minecraft:crafting_shaped",
  "pattern": ["RRR", "RRR", "RRR"],
  "key": { "R": { "item": "uniyaml:ruby" } },
  "result": { "id": "uniyaml:ruby_block" },
  "category": "building"
}
```

两个 YAML 侧的人体工学处理：

- 原料支持简写：`"minecraft:stick"` → `{"item": ...}`，`"#minecraft:planks"` → `{"tag": ...}`，也接受 `{item: ...}` / `{tag: ...}` / 数组；
- 产物支持 `{item: ..., count: 2}`，内部转成 1.21 的 `{"id": ..., "count": ...}`（`count: 1` 时省略）。

内置 23 个原版配方类型的字段表（crafting_shaped / shapeless、四种烹饪、stonecutting、两种 smithing、以及各类 `crafting_special_*`）。**未收录的类型**（如 `create:crushing`）仍然可用：给一条 `UY020` 警告后字段原样透传，方便接 mod 配方。

校验还会跨字段检查：`pattern` 里出现的字符必须在 `key` 里定义，否则 `UY023`。

### 7.1 移除已有配方（原版 / 其他 mod 都可）

```yaml
recipe_remove:
  - id: minecraft:torch           # 精确 id
  - output: minecraft:chest       # 产物是箱子
    type: minecraft:crafting_shaped
  - input: minecraft:stick        # 任意输入格里有木棍
  - mod: create                   # 该命名空间下的全部配方
```

条件内字段是「与」，多条条件之间是「或」。离线自检会拿一组合成配方验证匹配语义：

```
$ .\tools\lint.ps1 --filters
== 配方过滤（4 条条件）==
  id=minecraft:torch  @recipe-remove.yaml:4:5
  移除  minecraft:torch
  移除  minecraft:chest
  移除  create:crushing/iron_ore
  保留  minecraft:iron_ingot_from_smelting
```

真机验证（服务端启动日志）：

```
> Loaded 1293 recipes
> UniYAML: 移除 2 条配方（原 1293 条，剩余 1291 条）
```

**实现要点**：原版没有"删除配方"的数据包机制，只能在 `RecipeManager` 加载后过滤再 `replaceRecipes`。
我们的重载监听器排在原版之前、重载又是跨 tick 的，所以不做"固定插入点"，
而是用 **tick 代际检测**（配方数 + 条件签名）：变了才应用，天然与顺序无关。

导出数据包（不启动游戏）：

```powershell
.\tools\lint.ps1 --emit build\datapack examples\scripts
```

### 7.2 战利品表：`loot:`

原版战利品表是嵌套很深的 JSON（一池一池、条件套函数）。常见需求其实只有一句"这个方块掉什么"，所以 `loot:` 提供两层：

```yaml
loot:
  uniyaml:ruby_ore:            # 不带 `/`：按方块掉落写进 loot_table/blocks/ruby_ore.json
    drops:
      - item: uniyaml:ruby
        count: 1..3
        fortune: true
        no_silk_touch: true    # 和原版矿石同构：精准采集时改掉方块本身
      - item: uniyaml:ruby_ore
        silk_touch_only: true
        explosion_decay: false

  uniyaml:chests/ruby_cache:   # 带 `/`：直接按表路径写
    table: { type: minecraft:chest, pools: [...] }   # 完整表原样透传
```

支持的掉落选项：`item` / `tag`（二选一）、`count`（整数、`"1..3"`、`{min,max}` 或完整数量提供器）、
`chance`（0–1）、`weight`、`fortune`、`smelt`、`silk_touch_only`、`no_silk_touch`、`explosion_decay`、`expand`（tag 条目）。

编译产物就是原版格式，**字段与 1.21.1 原版数据包逐项对齐**（`match_tool` 的 `predicates.minecraft:enchantments`、
`apply_bonus` 的 `uniform_bonus_count`、`explosion_decay` 函数等），不是自造格式：

```json
{
  "type": "minecraft:block",
  "pools": [{ "rolls": 1.0, "entries": [{ "type": "minecraft:item", "name": "uniyaml:ruby",
    "conditions": [{ "condition": "minecraft:inverted", "term": { "condition": "minecraft:match_tool", ... } }],
    "functions": [{ "function": "minecraft:set_count", "count": { "type": "minecraft:uniform", "min": 1, "max": 3 } },
                  { "function": "minecraft:apply_bonus", "enchantment": "minecraft:fortune", ... }] }] }],
  "random_sequence": "uniyaml:ruby_ore"
}
```

战利品表是**数据期**内容：`/uniyaml reload` 后原版会重新读注册表并校验（`LootDataType`），
改错会在日志里出现 `Found loot table element validation problem`，不会静默生效。

自检 14/14：`--loot-check`（路径推断、区间→`uniform`、精准采集取反、`explosion_decay` 逐条可控、
`table` 透传、两次编译逐字节一致、四个错误码、坏表整张不产出）。

### 7.3 世界生成：`worldgen:`

写一段矿石配置，一次生成三份文件：

```yaml
worldgen:
  uniyaml:ruby_ore:
    ore:
      block: uniyaml:ruby_ore
      size: 9
      count: 4
      height: {min: -16, max: 48}
      targets:
        - stone_ore_replaceables
        - {tag: deepslate_ore_replaceables, block: uniyaml:deepslate_ruby_ore}
      biomes: "#minecraft:is_overworld"
```

产出：

| 文件 | 内容 |
| --- | --- |
| `worldgen/configured_feature/<路径>.json` | `minecraft:ore` + 按标签替换的 `targets` |
| `worldgen/placed_feature/<路径>.json` | `count` / `in_square` / `height_range` / `biome` |
| `worldgen/biome_modifier/<路径>.json` | `neoforge:add_features`（`biomes` 写成 `false` 可关闭） |

**这里有一条必须说清楚的边界**：世界生成注册表是在**服务器对象构造之前**由 `WorldLoader.load`
读取的（比 `ServerAboutToStartEvent` 还早），`/reload` 不会重读。所以：

- 脚本内容在**模组构造期**就编译并塞进虚拟数据包（和 `items`/`blocks` 同一个时机），这样首次启动就能被读到；
- 改完 `worldgen` **必须重启服务器**，`/uniyaml reload` 会报 `UY064` 提示；
- 重启也只影响**尚未生成的区块**，已生成的地形不会重写；
- Fabric 不读 `neoforge:add_features`，所以那边只生成特征、不会自动加入生物群系——
  启动日志会明确告警，而不是让你以为生效了。

启动后会打一行真实装载结果（读的是注册表，不是"我写出了几个文件"）：

```
UniYAML: 世界生成已装载 configured_feature 1/1、placed_feature 1/1
```

自检 11/11：`--worldgen-check`（三份文件、深板岩变体、放置顺序、`height` 原样透传、
`biomes: false`、四个错误码）。完整字段表、阶段时序与 Fabric 差异见
[docs/loot-worldgen.md](docs/loot-worldgen.md)。

### 7.4 特殊配方：数据包缩写

Create 序列装配、自然灵气树仪式、工业先锋溶解室这类配方本质是数据包 JSON。现在可以直接写短：

```yaml
recipes:
  uniyaml:precision_mechanism_from_gold:
    assembly:                        # 展开成 create:sequenced_assembly
      input: minecraft:gold_ingot
      transitional: create:incomplete_precision_mechanism
      loops: 2
      results:
        - {item: create:precision_mechanism, chance: 1.0}
      steps:
        - deploying: {with: create:cogwheel}
        - filling: {fluid: minecraft:water, amount: 250}
        - pressing: {}
```

`transitional` 自动成为每一步的原料与产出，步骤类型自动补 `create:` 前缀，
流体自动包成 `neoforge:single` 元素。未收录的模组类型还支持原料/产物简写：

```yaml
recipes:
  naturesaura:tree_ritual/nature_altar:
    type: naturesaura:tree_ritual
    ingredients: [create:creative_blaze_cake, "#minecraft:planks"]   # 字符串/标签自动包裹
    sapling: minecraft:oak_sapling
    output: {item: naturesaura:nature_altar, count: 1}
    time: 100
```

真机验证：序列装配示例在 Create 环境里 `Loaded 2831 → 2832`，且进入配方快照。
完整规则与三个模组的对照示例见 [docs/special-recipes.md](docs/special-recipes.md)。

**任意模组的模板可以自动生成**：契约里有字段名/形状/元素键，命令行按类型写出骨架，
编辑器里在 `type:` 下面选「补全字段（按契约生成）」也能得到同一份结构。

```powershell
.\tools\lint.ps1 --recipe-templates config\uniyaml\templates
```

（40 个类型 = 当前装了什么模组；模板本身能通过校验，直接复制改值。）

### 7.5 进度/成就：`advancement:`

```yaml
advancement:
  uniyaml:root:
    title: 红宝石
    description: 获得一颗红宝石
    icon: uniyaml:ruby
    frame: task
    criteria:
      has_ruby:
        trigger: minecraft:inventory_changed
        conditions: {items: [{items: "uniyaml:ruby"}]}
    rewards: {experience: 10}
```

编译成 `data/<ns>/advancement/<path>.json`；`frame`、`background`、`parent`、
`requirements`、`rewards.loot/recipes/function` 均可用。自检/文档见
[docs/datapack.md](docs/datapack.md)。

### 8. 数据包直写：YAML 就是 JSON

`datapack:` 指令接收任意 `data/`、`assets/` 下的 JSON，用 YAML 写。因为 YAML 是 JSON 的超集，**原版 JSON 可以原样粘贴**；同时还能用锚点和合并键复用片段。

```yaml
_defaults: &block_loot      # `_` / `x-` 开头的顶层键是定义，不会被当成指令
  type: minecraft:block

datapack:
  # 原样粘贴的 JSON
  data/uniyaml/loot_table/blocks/oak_log_copy.json:
    {
      "type": "minecraft:block",
      "pools": [ { "rolls": 1.0, "entries": [ { "type": "minecraft:item", "name": "minecraft:oak_log" } ] } ]
    }

  # 合并键拉公共字段
  data/uniyaml/loot_table/blocks/ruby_ore.json:
    <<: *block_loot
    pools:
      - rolls: 1
        entries:
          - { type: minecraft:item, name: uniyaml:ruby }
```

- `<<` 合并键支持映射和映射列表，显式写的键优先；
- 路径不合法 `UY025`、值类型不支持（如 YAML 日期）`UY026`、合并键写错 `UY027`，都带行列报错。

### 8.1 目录简写与数据包校验

推荐用目录简写（自动补 `data/<命名空间>/` 与 `.json`）：

```yaml
datapack:
  namespace: mymod
  advancement/root:
    criteria: {has_ruby: {trigger: minecraft:inventory_changed}}
  loot_table/blocks/ruby_ore:
    pools:
      - rolls: 1
        entries: [{type: minecraft:item, name: mymod:ruby}]
  tags/item/ruby:
    values: [mymod:ruby, minecraft:diamond]
```

- 目录简写覆盖 advancement、loot_table、recipe、tags/*、predicate、item_modifier、
  function、worldgen/*、dimension、damage_type 等；完整 `data/...json` 仍原样透传；
- 本地形状校验：`advancement` 必须有非空 `criteria`、`loot_table` 必须有 `pools`、
  `tags` 必须有 `values`、`item_modifier` 必须有 `function`（`UY090`）；
- `tags/item|block|fluid` 的值会对照 `registry.json`，未知 id 报 `UY092`；
- 编辑器补全目录、常用字段，以及 `name`/`item`/`icon`/`values` 里的物品 id；
- 语义高亮区分命名空间 id、标签、键、数字、类型 id。

详见 [docs/datapack.md](docs/datapack.md)。

### 8.2 快速修复（Ctrl+.）

诊断都能直接修，覆盖数据包与配方：

| 诊断 | 修复 |
| --- | --- |
| `UY025` 数据包路径不合法 | 补成 `data/<ns>/<目录>/<name>.json` |
| `UY090` 数据包形状不对 | 补 `criteria` / `pools` / `values` / `function` / `type` 骨架 |
| `UY092` / `UY040` 引用不存在 | 改成注册表里最接近的 id |
| `UY003` 缺少必填字段 | 按字段补 `ingredients` / `results` / `key` / `pattern` 骨架 |
| `UY024` 原料映射缺 item/tag | 包成 `{item: ...}` / `{tag: ...}` |
| `UY006` 枚举非法 | 改成第一个合法值 |
| `UY026` 值类型不支持 | 加引号 |
| `UY038` 未知字段 | 删除该行 |
| `UY008` 重复的顶层指令 | 删除重复行，子项并入上一处 |
| `UY042` / `UY043` 拓扑 | 标记有意 / 写入 `allowed_cycles` |

规则见 [docs/quickfix.md](docs/quickfix.md)。

这是"包容"的兜底：战利品表、进度、世界生成、模型、blockstate 等还没有专用指令的内容，都能先写进来，等专用指令成熟再替换。

**回环验证**：把原版 `oak_log` 战利品表，以及三种真实配方（crafting_shaped / crafting_shapeless / smelting）原样塞进 YAML 再导出，与原始 JSON 做键序无关的语义比较——**3/3 完全相等**。

### 8.3 `universe.json`：启动后的一份全量快照

启动一次服务端后额外写出 `config/uniyaml/universe.json`（Create 环境约 2.1 MB），集中存放：

- `registries`：130 个动态注册表的 id（附魔、属性、效果、伤害类型、生物群系、结构、维度…）；
- `loot_tables`：1818 张战利品表的原始 JSON；
- `files.advancement` / `files.function` / `files.structure`：清单。

编辑器已经在用：`attribute:` / `enchantment:` / `effect:` / `damage_type:` / `biome:` /
`structure:` / `parent:` / `loot_table:` 的补全，以及 `UY093` 引用警告。

详见 [docs/universe.md](docs/universe.md)。

### 9. 物品与方块：模型 / 语言 / 标签自动生成

```yaml
items:
  uniyaml:ruby:
    texture: uniyaml:item/ruby   # 自动生成 item/generated 模型；也可用 model: 直接指定父模型
    stack: 64
    rarity: rare
    lang: { en_us: Ruby, zh_cn: 红宝石 }
    tags: [uniyaml:gems]
    name: 红宝石            # 自定义显示名
    lore: ["第一行", "第二行"]  # 提示框行

blocks:
  uniyaml:ruby_block:
    texture: uniyaml:block/ruby_block
    model_type: cube_all         # 默认 cube_all
    lang: { en_us: Ruby Block, zh_cn: 红宝石块 }
    tags: [uniyaml:ruby_blocks]  # 方块标签
    item_tags: [uniyaml:gems]
    name: 红宝石            # 自定义显示名
    lore: ["第一行", "第二行"]  # 提示框行    # 它的物品形态加入物品标签
```

一个物品生成物品模型、lang、物品标签；一个方块生成 blockstate、方块模型、物品模型、lang、方块/物品标签。

**跨文件聚合**是这一层的核心：多个文件会往同一个标签、同一个语言文件里加东西，所以 `ScriptData` 分成两类条目——"来源文件"和"聚合产物"，每次重载整体重建聚合产物：

```
data/uniyaml/tags/item/gems.json   ← content.yaml 的 ruby/ruby_nugget
                                     + content-more.yaml 的 sapphire
                                     + 方块的 item_tags
assets/uniyaml/lang/en_us.json     ← 两个文件的词条合并
```

重复定义同一 id 给 `UY028` 警告并保留第一个。实测：两份文件产出 16 个文件；连续两次 `--emit` 的 SHA256 完全一致（生成物确定性，diff 不会抖）。

> 确定性是**全局**约束，不只这两份文件：早期 `fence` / `wall` 的 multipart 用过 `Map.of`
> 建 JSON 对象，而 `Map.of` 的迭代顺序带 JVM 随机盐，连续两次 `--emit` 会差几个字节。
> 现在所有发往磁盘的 JSON 对象都走保序的 `JsonObjects.object` / `LinkedHashMap`，
> 四次 `--emit` 逐字节相同（`tools/regression.ps1` 的第一段断言）。

### 9.1 物品 / 方块属性（注册期，需重启）

```yaml
items:
  uniyaml:ruby_apple:
    food: {nutrition: 4, saturation: 0.3}     # nutrition 必填
  uniyaml:ruby_sword:
    tool: sword                                # sword|pickaxe|axe|shovel|hoe
    tier: diamond                              # wooden|stone|iron|gold|diamond|netherite
    durability: 500                            # 覆盖材质自带耐久
blocks:
  uniyaml:ruby_block:
    hardness: 5.0
    resistance: 6.0
    light: 7
    sound: metal
    requires_tool: true
```

真机注册日志：

```
UniYAML: 注册物品 uniyaml:ruby_apple（食物 4/0.3）
UniYAML: 注册物品 uniyaml:ruby_sword（sword/diamond，耐久 500）
UniYAML: 注册方块 uniyaml:ruby_block（硬度 5.0，抗爆 6.0，发光 7，音效 metal，需正确工具）
UniYAML: 启动期注册 3 个物品、1 个方块
```

约束是**编译期**校验的：`tool` 缺 `tier`、`tier` 单独出现、`nutrition` 越界都会直接报错；有耐久或工具属性的物品自动不可堆叠。

### 10. 虚拟资源包：内容直接进游戏

`ScriptData` 里的内容通过 `ScriptPackResources` 暴露成 Minecraft 的 `PackResources`，在 `AddPackFindersEvent`（模组总线）里注册成一个**始终启用、置顶**的包；数据包和资源包各注册一次，读同一份内容，只是按 `data/` 与 `assets/` 分开暴露。

关键 API 全部对照真实源码实现（不是猜的）：

| 点 | 依据 |
| --- | --- |
| `Pack.ResourcesSupplier` 两个方法 | `Pack.java` 的 `openPrimary` / `openFull` |
| `Pack.readMetaAndCreate(...)` 返回 null 表示元数据缺失 | 同文件 |
| `PackSelectionConfig(required, position, fixedPosition)` | 同名 record |
| `pack.mcmeta` 需要 `description` / `pack_format` / `supported_formats` | `PackMetadataSection.CODEC` |
| 版本号 34（资源）/ 48（数据） | `version.json` 的 `pack_version` |

因为一个包要同时服务两种类型，`supported_formats` 写成 `[34, 48]`，否则其中一边会被判"版本不兼容"。

路径解析、命名空间划分、列表语义都在纯 Java 的 `PackIndex` 里，所以能离线自检（`--pack-check`）：

```
== 包索引自检 ==
  [OK]   索引条目数 17 == 输入 17
  [OK]   数据包命名空间: [uniyaml]
  [OK]   资源包命名空间: [uniyaml]
  [OK]   data 资源可逐个查到: 8/8
  [OK]   list(recipe) 返回 3 个文件且都是 .json
  [OK]   根目录包含 pack.mcmeta
  [OK]   pack.mcmeta 的 pack_format 是 48
```

`--pack <dir>` 还会写出一份可直接拖进 `datapacks/` 或 `resourcepacks/` 的完整包（含 `pack.mcmeta`）。

### 11. 物品/方块注册：启动期编译与重启边界

注册只能发生在模组构造期，而服务端启动晚得多。所以 `UniYaml` 构造函数里先做一次**启动期编译**（`ContentBootstrap`），只取 `items` / `blocks`：

- 物品 → `DeferredRegister.Items`，`stack` → `stacksTo()`，`rarity` → `Rarity`；
- 方块 → `registerSimpleBlock` + `registerSimpleBlockItem`（自动带方块物品）；
- 只注册 `uniyaml:` 命名空间，别的命名空间交给对应模组自己注册。

**边界要清楚**：`/uniyaml reload` 只重载数据包内容（配方、标签、模型、语言），**不会**重新注册物品/方块。改了内容定义后重载会得到 `UY029` 警告，提示需要重启——而不是静默无效。

离线可验证会注册什么：

```
$ .\tools\lint.ps1 --content x-lint\clean
启动期内容: 物品 3、方块 1、诊断 0
  物品  uniyaml:sapphire    →  注册为 uniyaml:sapphire
  物品  uniyaml:ruby        →  注册为 uniyaml:ruby
  物品  uniyaml:ruby_nugget →  注册为 uniyaml:ruby_nugget
  方块  uniyaml:ruby_block  →  注册为 uniyaml:ruby_block（含方块物品）
```

### 12. 热加载：对齐 KubeJS

| KubeJS | UniYAML |
| --- | --- |
| `/reload` 顺带重载脚本 | ✅ 挂在 `AddReloadListenerEvent` 上 |
| `/kubejs reload` 立即生效 | ✅ `/uniyaml reload` 重编译后**自动触发资源重载** |
| 单文件重载 | ✅ `/uniyaml reload <文件>`（KubeJS 没有） |
| 启动脚本需重启 | ✅ `UY029` 警告，而不是静默无效 |
| `/kubejs errors` | ✅ `/uniyaml errors` |
| 每次全量重编译 | ✅ 增量：文件缓存 + 内容哈希（只重编译改过的文件） |

**一个必须处理的顺序问题**：NeoForge 把 mod 监听器**追加在原版监听器之后**（`new ArrayList<>(listeners())` 再 `addAll`），所以脚本监听器执行时，配方管理器已经读完数据了。只"重载脚本"会变成假热载——数据看起来更新了，游戏里还是旧的。

处理方式是内容哈希：

- 重载后算一次生成内容的 SHA-256；
- 与上次相同 → 不额外动作（避免每次 `/reload` 都跑两轮）；
- 不同 → 追加一次资源重载，让排在后面的原版监听器读到新内容；
- 追加的那一轮会跳过运行时指令（`log`/`debug`），避免日志重复。

自检覆盖了这条不变量：

```
  [OK]   内容哈希稳定: 470e67144087…
  [OK]   内容变化会改变哈希（触发追加重载）
```

加载时机也理顺了：服务端启动时本身会经历一次资源重载，所以脚本在那时首次加载；`ServerStartedEvent` 只在"还没加载过"时兜底，不会重复执行。

### 13. 事件层：`on:` + 条件表达式 + 动作

```yaml
on:
  - event: player.logged_in
    when:
      - "player.health < 10"
      - "player.level >= 5"
    do:
      - message: "&c血量告急"
      - give: {item: minecraft:bread, count: 3}
```

`on` 接受单个绑定或绑定列表（顶层键同文件只能出现一次，列表形式解决了多事件问题）。

三层校验，全在编译期：

| 层 | 检查 | 错误码 |
| --- | --- | --- |
| 事件 | 事件名是否存在、属性名是否存在、条件是否布尔 | `UY030` / `UY032` / `UY033` |
| 表达式 | 词法/语法、类型匹配（数字比较、布尔运算） | `UY031` / `UY033` |
| 动作 | 动作名、字段名、必填、类型、枚举 | `UY035` / `UY002` / `UY003` / `UY004` |

表达式引擎是手写的递归下降（比较、布尔、四则、括号、属性引用），**不是** JS：属性必须出现在事件定义里，写错立刻报错并给出可用列表。

`--events` 用事件定义里的样例值做 dry-run：

```
== 事件绑定（dry-run，样例值来自事件定义）==
  player.logged_in  @events.yaml:3:5
    条件 `player.health < 10`                     → true
    条件 `player.level >= 5`                      → true
    动作: message, give, sound
    总判定: 触发
  block.right_clicked  @events.yaml:12:5
    条件 `block.id == "minecraft:diamond_block"`  → false
    动作: message, title
    总判定: 不触发
```

内置 **12 个事件**、**12 个动作**：

| 事件 | 可取消 | 属性 |
| --- | --- | --- |
| `player.logged_in` / `player.logged_out` | — | player.name / health / level |
| `player.death` | ✅ | player.name / health / x |
| `player.respawn` | — | player.name / health |
| `player.chat` | ✅ | player.name / message |
| `block.right_clicked` / `block.break` / `block.placed` | ✅ | block.id / x / y / z |
| `item.right_clicked` | ✅ | item.id |
| `entity.hurt` | ✅ | entity.type / health |
| `server.started` | — | — |
| `level.tick` | — | 已定义、未接线（热路径待评估） |

| 动作 | 说明 |
| --- | --- |
| `message` / `title` | 聊天 / 标题（支持 `&` 颜色码） |
| `give` / `xp` / `effect` | 物品 / 经验 / 状态效果 |
| `heal` / `damage` / `teleport` | 治疗 / 伤害 / 传送 |
| `set_block` / `sound` / `run_command` | 放方块 / 播音效 / 以玩家身份执行命令 |
| `log` / `cancel` | 调试日志 / 取消事件 |

`/uniyaml events` 可查看当前绑定；`--events` 可离线 dry-run。

### 17. 事件运行时：真的执行

编译通过只是一半，另一半是把绑定挂到真实事件上：

| 脚本事件 | NeoForge 事件 | 属性 |
| --- | --- | --- |
| `player.logged_in` | `PlayerEvent.PlayerLoggedInEvent` | name / health / level |
| `player.logged_out` | `PlayerEvent.PlayerLoggedOutEvent` | name |
| `player.death` | `LivingDeathEvent` | name / health / x |
| `block.right_clicked` | `PlayerInteractEvent.RightClickBlock` | block.id / x / y / z + player.* |
| `item.right_clicked` | `PlayerInteractEvent.RightClickItem` | item.id + player.* |
| `entity.hurt` | `LivingDamageEvent.Pre` | entity.type / health |
| `server.started` | `ServerStartedEvent`（脚本加载后派发） | — |
| `level.tick` | 已定义、暂未接线（每 tick 热路径，等性能评估） | — |

派发逻辑（`EventRuntime`）：

1. 没有绑定的事件**直接返回**——热路径零开销；
2. 条件用样例之外的**真实值**求值（`Evaluator`）；
3. 动作按顺序执行；`cancel` 在全部动作跑完后统一生效；
4. 单条绑定出错不影响其它绑定，错误按「脚本位置 + 异常类型」**5 秒节流**，避免刷屏；
5. 只处理 `ServerPlayer`，客户端不重复执行副作用。

`&` 颜色码会转成真实组件（`TextParser`），`give` 背包满了会掉落而不是吞掉，`run_command` 以玩家身份执行。

动作支持两种写法：字段映射 `give: {item: ..., count: 3}`，以及单字段简写 `message: "hi"`；无参动作可以裸写 `- cancel`。

### 14. 契约探测：把"猜 schema"换成"问 codec"

样本推断的实测数字很说明问题：1290 个原版配方、9 个可比类型里，**字段集合 precision/recall 1.000，但必填性只有 0.659**——而且错误方向全是"把可选判成必填"。这种数字不能拿来报错。

所以不推断，改探测。Minecraft 的 codec 就是权威规范：

| 探测器发出的文档 | codec 的反馈 | 得到的结论 |
| --- | --- | --- |
| `{}` | `Missing required field: pattern` | 一个精确的必填字段 |
| 补上 pattern | 下一个 missing | 继续 |
| 构造到通过 | 接受 | 必填集合完整且精确 |
| 加一个候选字段 | `Unknown field: foo` | 该字段不存在 |
| 候选字段被接受 | 通过或换了个错误 | 字段存在（可选） |

算法在 `RecipeProbe`：**构造必填字段 → 候选名发现可选字段 → 值类型试错**。因为判定者是解析器本身，结果在定义上就是正确的。

自检（用按真实 codec 规则实现的模拟 oracle）：

```
类型 23；字段 precision=1.000 recall=1.000；必填集合一致 23/23
```

真实适配器 `RecipeCodecOracle` 用 `Recipe.CONDITIONAL_CODEC` + `RegistryOps` 做同样的判定，服务端用 `/uniyaml probe <类型>` 直接跑：

```
/uniyaml probe create:crushing
探测 create:crushing（37ms）：5 个字段
  ingredients  数组  必填
  processing_time  数字  可选
  ...
```

**风险被收口在一处**：算法与真实 codec 之间只隔着一个 `OracleMessage`（把报错文本解析成"缺哪个字段/哪个字段非法"）。如果某个版本的 DFU 改了措辞，探测会安全放弃并留下 note，而不是给出错误契约。`/uniyaml probe` 会把原始错误一并显示，方便校准这个匹配规则。

### 分级承诺：低置信度不拦人

| 级别 | 来源 | 行为 |
| --- | --- | --- |
| A 强校验 | oracle 探测 / 手写基线 | 报错 |
| B 弱校验 | 静态提取、样本推断 | 只警告 |
| C 透传 | 探测不到 | 不校验，原样写入 |

生产可用的含义不是"什么都知道"，而是**"说出来的必须对"**：A 级只来自 oracle，假报错概率按构造为零；66% 的必填性推断永远待在 B 级。

### 15. 多加载器：把差异压到五件事

KubeJS 在 1.21+ 只支持 NeoForge，Fabric / Forge 1.21.1 没有官方替代——这是最明确的机会。做法不是写三份代码，而是让加载器差异只剩五件事：

| 关注点 | 是否加载器相关 |
| --- | --- |
| 编译、校验、数据包生成、契约、表达式 | ❌ 纯 Java（core） |
| 命令、`PackResources`、重载监听器、Brigadier | ❌ Minecraft 通用（common） |
| 入口、配置目录、内容注册、资源包注入、事件总线 | ✅ 收口在 `Platform` 接口 |

```
core/      纯 Java，零 Minecraft 依赖
common/    ScriptManager、命令、ScriptPackResources、重载监听器
platform/  Platform 接口 + CommonHooks（三家调同一套钩子）
neoforge/  NeoForge 入口与注册（已完成）
fabric/    Fabric 入口与注册（计划）
forge/     Forge 入口与注册（计划）
```

`CommonHooks` 只有三个方法（注册命令、服务端启动、重载监听器），三个加载器的入口类各自调用它们。详细对照表、Fabric/Forge 草图、构建布局与里程碑都在 [docs/loaders.md](docs/loaders.md)。

最终验收标准是 M5：**同一份 YAML 在三个加载器产出逐字节相同的数据包**——这正是现在没人能做到的事。

### 16. 契约格式：按公开标准设计

契约是生态扩展点，所以格式不能是内部私有的。v1 规范见 [docs/contracts-spec.md](docs/contracts-spec.md)，可执行版本是 [schema/uniyaml-contracts-1.schema.json](schema/uniyaml-contracts-1.schema.json)。

规范里几条硬性约定：

- **版本绑定**：文件必须声明 `minecraft` / `loader`，可声明 `loaderVersion` 与各 mod 版本；对不上的文件整体拒绝，mod 版本过期的文件不参与合并；
- **扩展命名空间**：`x-*` 任意层级可放厂商信息，读取方必须忽略；**不认识的非 `x-` 标准键必须拒绝**——防止格式悄悄分裂；
- **信任分级**：`local > official > community > auto`，`auto` 不允许产生"错误"级校验；
- **冲突规则**：形状/必填性不一致时按 `(等级, 置信度)` 择优；高等级压过低等级算"按信任解决"，同级冲突标为"争议"，该契约降级为 B；
- **规范输出**：契约按 id 排序、字段按名排序，便于跨工具比对；
- **一致性等级**：L1 读取 / L2 生产 / L3 编辑，声明兼容时需注明。

合并治理的自检（`--contracts`）跑 10 条断言：

```
  [OK]   版本不匹配的文件被拒绝
  [OK]   mod 版本过期的文件被排除
  [OK]   create:crushing 为 A 级
  [OK]   本地修正生效：processing_time 变为可选
  [OK]   同级冲突判为争议，contract 降级为 B
  [OK]   非法契约文件被指出问题（4 条）
```

结构校验是独立实现（`ContractValidator`），报错带 JSON 路径，第三方工具可以直接复用：

```
$.foo: 未知键；标准之外的键必须以 `x-` 前缀命名
$.contracts[0].id: id 必须形如 namespace:path，实际 `Bad Id`
$.contracts[0].fields[1].name: 同一契约内字段名重复 `a`
$.contracts[0].fields[1].shape: 未知形状 `widget`
```

**格式策略**：JSON 是规范格式，YAML 是作者输入格式（`--normalize` 转成规范 JSON 再分发）。版本号必须加引号，YAML 把 `1.21` 解析成数字会被明确拒绝：

```
$ .\tools\lint.ps1 --normalize examples\contracts-invalid\unquoted-version.yaml
契约文件不合规（1 项）:
  - $.minecraft: 必须是字符串（YAML 里请加引号，例如 "1.21.1"）；实际是Double `1.21`
```

## 环境

| 项 | 版本 |
| --- | --- |
| Minecraft | **1.21.1**（既有） / **1.20.1**（新增，见 [docs/versions.md](docs/versions.md)） |
| NeoForge | 1.21.1 → 21.1.251；1.20.1 → `net.neoforged:forge:1.20.1-47.1.106` |
| Java | 21（`JAVA_HOME` = `E:\jdk-21\jdk-21.0.12.1+1`） |
| Gradle | 8.9（wrapper） |
| 构建插件 | NeoGradle 7.0.145（本地插件仓库） |
| YAML | SnakeYAML 2.2（YAML 1.2 core 解析） |
| 映射 | 官方 Mojang mappings（无需 mixin refmap） |

**数据包语法按目标版本切换**：`--target 1.20.1`（或游戏内自动探测）会把目录名改成
复数、物品栈字段改成 `item`、包格式号改成 15。同一份 YAML 两个版本都能出包，
差异表与自检见 [docs/versions.md](docs/versions.md)。

## 常用命令

```powershell
.\gradlew.bat build        # 编译打包（需先解决网络）
.\gradlew.bat runClient
.\gradlew.bat runServer
.\gradlew.bat runData

.\tools\lint.ps1           # 离线校验脚本（不依赖以上任何一步）
.\tools\lint.ps1 --scaffold config\uniyaml\scripts   # 写出首次运行示例
.\tools\lint.ps1 --recipe-templates config\uniyaml\templates   # 按契约生成各模组配方模板
.\tools\lint.ps1 --diag-check   # 诊断正确性自检（BOM/声明 id/定位/新旧环/UY042）
.\tools\lint.ps1 --refs         # 引用完整性单元自检
.\tools\lint.ps1 --cache   # 增量编译自检
.\tools\lint.ps1 --schema  # 打印 JSON Schema
.\tools\lint.ps1 --safety-check                            # 路径安全自检（id / 写盘越界）
.\tools\lint.ps1 --version-check                          # 1.20.1 / 1.21.1 数据包语法差异自检
.\tools\lint.ps1 --target 1.20.1 --emit build\pack-1.20.1 examples\scripts   # 按旧版语法出包
.\tools\lint.ps1 --emit build\datapack examples\scripts   # 导出数据包
.\tools\lint.ps1 --pack build\pack examples\scripts       # 导出完整资源包（含 pack.mcmeta）
.\tools\lint.ps1 --pack-check examples\scripts            # 包索引自检
.\tools\lint.ps1 --content examples\scripts               # 打印启动期会注册的物品/方块
.\tools\lint.ps1 --events examples\scripts                # 事件绑定 dry-run（样例值求值）
.\tools\lint.ps1 --probe                                  # 契约探测自检（模拟 oracle）
.\tools\lint.ps1 --contracts                              # 契约治理自检
.\tools\lint.ps1 --contracts-report --contracts-dir <dir>  # 契约覆盖度报告（发布前/CI 检查点）
.\tools\lint.ps1 --filters                                # 配方移除规则自检
.\tools\lint.ps1 --vars                                   # 持久变量 + 运行时模板边界自检
.\tools\lint.ps1 --conformance                            # 一致性用例（第三方可复现）
.\tools\lint.ps1 --normalize x.yaml --out x.json          # YAML/JSON → 规范 JSON
.\tools\latency.ps1                                      # LSP 延迟预算（p95 < 100ms）
.\tools\lsp-ref-check.ps1                                # 编辑器引用检查（声明不误报/位置在值上）
node tools\lsp-refresh-check.js                          # 契约改写后编辑器是否自动刷新（真进程会话）
.\tools\typecheck.ps1      # 对真实 MC/NeoForge 类做编译检查（不用 Gradle）
.\gradlew.bat runServer -Pprecompile                          # 预编译（无客户端，自动退出：0 通过 / 2 有内容被游戏丢弃）
.\tools\precompile.ps1 -Instance <实例> -DryRun                 # 预编译 launcher（只装配实例，不重实现加载）
```

## 目录结构

```
src/main/java/com/uniyaml/
  core/                     纯 Java，不依赖 Minecraft
    SourceSpan/SourceFile   位置与源码
    YamlReader              compose() + 保留行列 + 重复键检测
    Diagnostic              错误码 / 渲染 caret 片段
    Directive/FieldSpec     指令契约（单一事实来源）
    DirectiveRegistry       内置指令表
    ScriptCompiler          校验 → Instruction 列表
    ScriptCache             增量编译（mtime+大小 → 哈希兜底）
    ScriptData              生成的数据包内容（内存，按来源文件分组）
    SchemaGenerator         指令表 → JSON Schema
    recipe/                 配方契约 + 校验 + JSON 生成（原版 23 个类型）
    DatapackValidator       任意 data/ assets/ JSON 直写
    DatapackEmitter         汇总所有指令 → 资源路径 → JSON（含跨文件聚合）
    content/                物品/方块定义、校验、模型与标签生成
    pack/                   包索引（纯 Java）+ pack.mcmeta 生成
    JsonWriter              紧凑 JSON 序列化
  pack/                     Minecraft 适配层：ScriptPackResources / ScriptPackFinder
  neoforge/                 NeoForge 平台实现（入口由 UniYaml 调起）
  platform/                 Platform 接口 + CommonHooks（加载器无关的接线点）
  probe/                    真实 codec 判定器（RecipeCodecOracle）
docs/contracts-spec.md      契约格式公开规范（v1）
docs/yaml.md                YAML 1.2 core 方言与自检
docs/lsp.md                 语言服务器能力与 Java 定位
docs/composition.md         include / 变量 / 深层合并
docs/loaders.md             多加载器方案
schema/                     契约 JSON Schema（公开标准）
spec/conformance/           一致性用例约定
examples/contracts/         合法契约样例（治理自检输入）
examples/contracts-invalid/ 非法契约样例（结构校验输入）
  cli/LintMain              离线 lint / --emit / --cache 自检入口
  script/                   Minecraft 侧
    ScriptManager           扫描 / 编译 / 分发 / 错误汇总 / 生成 schema
    ScriptHandler           执行器接口
    handlers/               log、debug
  command/UniYamlCommand    /uniyaml reload|status
  event/UniYamlEvents       服务端启动加载 + 命令注册
examples/scripts/           示例脚本（含故意写错的，给 lint 演示用）
tools/lint.ps1              离线校验脚本
```

## 脚本格式

```yaml
log:
  - "UniYAML 已加载"
  - "第二条"

debug:
  name: "启动检查"
  level: warn      # info / warn / error
```

根节点是映射，**键 = 指令**。游戏内 `/uniyaml reload` 重载，`/uniyaml status` 查看目录、已生效文件、已定义指令。

### 17.1 持久变量：让事件有记忆

变量是**全局数值**，跨事件、跨重载、跨重启保留，存在世界存档的 `uniyaml-vars.json`：

```yaml
on:
  - event: server.started
    when:
      - "vars.boots < 3"
    do:
      - add_var: {name: boots, delta: 1}
      - log_var: {name: boots}
```

规则：

- 条件里写 `vars.<name>`，类型固定为数值；**未赋值按 0**（不需要提前声明）；
- 动作：`set_var`（写）、`add_var`（增减）、`log_var`（调试输出）；
- 写盘是"脏标记 + tick 检查"，服务端停止时强制落盘；
- 变量名只能是小写字母、数字、下划线（编译期校验）。

自检输出（`tools/lint.ps1 --vars`，18 条）覆盖默认值、set/add、JSON 往返、
条件求值，以及下面 17.2 的模板边界。

**两条变量不是一回事，别混**：

| 写法 | 谁解析 | 未定义时 |
| --- | --- | --- |
| `${vars.x}` / `${pvar.x}` | 事件层（游戏内，按存档数据） | 按 0 渲染，**不报错** |
| `${my_var}` | 编译期（文件 `vars:` 作用域） | `UY113`，整份文件不生效 |

文件级变量用 `vars:` 块定义，或者写 `${VAR:-默认值}`；事件里的运行时模板则不在此列。

真机验证（连跑两次）：

```
第一次： [UniYAML] vars.boots = 1.0     文件: {"boots": 1}
第二次： [UniYAML] vars.boots = 2.0     文件: {"boots": 2}
```

### 17.2 文本模板：让变量可见

`message` / `title` / `log` 的文本支持 `${路径}`，路径可以是事件属性或变量：

```yaml
- log: "启动第 ${vars.boots} 次"
- message: "&a欢迎 ${player.name}，这是第 ${vars.boots} 次启动"
```

编译期校验每个路径：既不是事件属性、也不是 `vars.<name>` 就报 `UY037`：

```
error[UY037]: 模板里的 `${player.health}` 不是这个事件的属性
= 提示: 可用属性: ；变量用 ${vars.<name>}
```

真机验证：

```
[UniYAML] vars.boots = 1.0
[UniYAML] 启动第 1 次
```

**编译期边界**：`on:` 整棵子树不做文件变量插值，`${...}` 原样留到游戏里渲染；
`${vars.x}` / `${pvar.x}` 在任何位置也不按“文件变量未定义”处理。
这条边界是有代价才换来的——曾经把两者混在一起，`${player.name}` 和 `${vars.boots}`
被文件插值层判成 `UY113`，而错误会让**整份脚本不生效**，事件静默消失。
现在反过来也有守卫：真正拼错的文件变量仍然报 `UY113`。

```powershell
.\tools\lint.ps1 --vars
```

**玩家级变量**：`pvar.<name>` 按 UUID 分开存，进 `uniyaml-player-vars.json`：

```yaml
on:
  - event: player.chat
    when:
      - 'message == "checkin" && pvar.checkin < 1'
    do:
      - add_pvar: {name: checkin, delta: 1}
      - message: "&a签到成功，这是第 ${pvar.checkin} 次"
```

- 动作：`set_pvar` / `add_pvar` / `log_pvar`（需要玩家上下文）；
- 模板 `${pvar.<name>}` 同样可用；
- 没有玩家的事件（如 `server.started`）里 `pvar.*` 不可用，条件按 0 处理；
- 两个文件都在世界存档目录下，写盘共用同一套脏标记机制。

离线自检 15/15（含玩家变量的默认值、set/add、JSON 往返、条件求值）。

## 网络与构建说明

`maven.neoforged.net` 在这台机器上不可达。方案：**复用本机已有的离线仓库**。

- 插件：`gradle/local-plugin-repo` 里的 NeoGradle marker POM；
- 依赖：`gradle/local-repo`（一个指向本机其他 NeoForge 工程离线仓库的目录联接，约 211MB，已 gitignore）；
- 构建脚本里把所有指向 `maven.neoforged.net` 的仓库重定向到 `gradle/local-repo`；
- 换到能直连的机器时：删掉 `gradle/local-plugin-repo` 与仓库重定向，把插件版本换成官方即可。

### 真机验证（2026-11-14）

```
> UniYAML: 启动期注册 2 个物品、1 个方块
> UniYAML: 已挂载脚本数据包
> Loaded 1290 recipes                      ← 首轮（脚本尚未生成内容）
> UniYAML: 触发启动后资源重载（15 个数据包文件）
> Loaded 1293 recipes                      ← 追加重载：1290 + 我们生成的 3 条
> UniYAML: 生效 5 个脚本文件（重编译 0，缓存 5）· 0 条诊断
> UniYAML: 资源重载完成
```

第一次真实运行抓出两个**只有真机能发现**的 bug：

1. **资源包索引是构造时快照**：`ScriptPackResources` 在服务端启动早期被创建，当时脚本还没跑，索引为空，之后追加重载读到的仍是空快照 → 改成按 `ScriptData.version()` 惰性重建。
2. **`listResources` 的路径语义**：原版 `FilePackResources` 返回的是**相对命名空间根、含目录**的路径（`tags/item/gems.json`），我们返回了相对目录的 `gems.json`，导致 `TagLoader` 的 `fileToId` 越界。

这两条都不是类型检查能发现的——所以"编译通过"和"跑起来"之间确实隔着一道必须跨过的坎。

### 客户端验证（2026-11-14）

```
> Reloading ResourceManager: vanilla, mod_resources, mod/uniyaml, mod/neoforge, uniyaml_scripts
> UniYAML: 生效 3 个脚本文件（重编译 3）· 0 条诊断
> (无 “Unable to load model” / blockstate 错误)
> Missing textures in model uniyaml:ruby#inventory: uniyaml:item/ruby
```

客户端侧要点：

1. 客户端没有服务端实例，脚本原先是**从不加载**的，所以模型/语言根本不生成 → 新增 `ClientScriptReloadListener`（`RegisterClientReloadListenersEvent`），用 `reload(null, ...)` 生成资源；
2. 生成时机必须在**第一次资源重载开始之前**：放在注册监听器时执行，模型第一次就能读到；放在 `FMLClientSetupEvent` 就晚了一轮（实测无效）；
3. 剩下的 **Missing textures 告警是预期行为**：我们只生成模型 JSON，不生成 PNG，贴图需要用户提供。后续可加 `color:` 自动生成占位贴图（需要在 `ScriptData` 里支持二进制资源）。

### 与 KubeJS 共存：它管行为，我们管数据

不抢行为面，把数据面做成 KubeJS 能调用的能力：

```js
const Uni = Java.loadClass('com.uniyaml.api.UniYaml')
Uni.tagItems('c:ingots')                 // 标签内容（离线快照）
Uni.recipesProducing('minecraft:torch')  // 产出它的配方 id
Uni.contractFields('create:crushing')    // 契约字段
```

全部只读查询，不注册、不改数据。KubeJS 的运行时配方对我们不可见，我们的数据包配方对 KubeJS 可见（可被它删改）。详见 [docs/kubejs-coexistence.md](docs/kubejs-coexistence.md)。

### 在 VS Code 里试（一条命令）

```powershell
.\tools\vscode.ps1          # 装扩展（零配置：语言服务器从 mods\uniyaml-*.jar 启动）
.\tools\vscode.ps1 -Dev     # 开发用：直接从源码开一个窗口并打开 demo
```

装好后打开游戏目录（例如 `%APPDATA%\.minecraft`），再打开 `config/uniyaml/scripts/example.yaml`。你会看到：

- `typo_field` 红波浪线（UY002，附带可用字段）；
- `no_such_template` 红波浪线（UY044，提示可用模板）；
- `recipe_remove` 那行的黄波浪线（UY042，说明删掉后谁失去来源），光标放上去有 **快速修复**：一键写 `allow_orphans: true`。
- 补全：在配方体里按 `Ctrl+Space` 会按当前 `type` 给字段（必填/可选、可选值）；`template:` 处给模板名；
- 悬停：指令显示阶段（启动期/数据期/运行期），配方类型显示字段表，`template:` 显示定义位置；
- 跳转：`template:` 上 `Ctrl+Click` 跳到 `_templates` 定义（支持跨文件）。

不开 GUI 也能验证诊断：

```powershell
.\tools\lsp-demo-check.ps1
```

### 目录怎么放（和 KubeJS 的三个文件夹对齐）

只有一个脚本根目录 `config/uniyaml/scripts/`，内部推荐分 `startup/` 与 `server/`：

| KubeJS | UniYAML | 阶段 |
| --- | --- | --- |
| `startup_scripts/` | `scripts/startup/`（`items` / `blocks`） | 启动期，改完要重启 |
| `server_scripts/` | `scripts/server/`（配方、标签、补丁、断言） | 数据期，热重载 |
| `client_scripts/` | 不设 | 模型/语言自动生成；客户端行为不做 |

**阶段由指令决定，不由目录决定**：放错目录不会静默失效；但把启动期和可重载指令混在一个文件里会报 `UY063`（因为改完 items 再 `/reload` 是无效的）。详见 [docs/folders.md](docs/folders.md)，示例见 `examples/layout/`。

每次重载还会写 `config/uniyaml/phases.json`（文件 → startup/data/runtime/mixed，附计数），离线可用 `.\tools\lint.ps1 --phases <目录>` 查看。

### DSL 边界：三条不可越过的线

YAML 的价值是"它是数据"。为了不滑向"用 YAML 写 JS"，明确三条硬线（详见 [docs/dsl-boundaries.md](docs/dsl-boundaries.md)）：

1. **生成器不写表达式**：只做 `${路径}` 模板替换，禁止算术/方法/条件；
2. **断言不写任意逻辑**：固定谓词 + 参数，禁止自写条件表达式；
3. **manifest 不让用户手写复杂配置**：由编译器生成，用户只读。

配套的"复杂度预算"：顶层指令 ≤ 20（现状 12）、单指令字段 ≤ 12、**编译期表达式 0**、用户手写 manifest 字段 0。

### 断言：把健康检查写成配置

固定谓词 + 参数，不是表达式语言：

```yaml
assert:
  - no_recipe_outputs: [minecraft:iron_ingot]
  - every_item_has_lang: [zh_cn, en_us]
  - no_cycle_outside: [[create:gearbox, create:vertical_gearbox]]
  - all_references_exist: true
```

真实快照下的输出：

```
error[UY050]: 断言失败：仍有配方产出 `minecraft:iron_ingot`  @assert-demo.yaml:2:5
error[UY050]: 断言失败：1 个物品缺少 `zh_cn` 语言条目  @assert-demo.yaml:3:5
```

未知谓词报 `UY051`；没有注册表快照时 `all_references_exist` 给 `UY052` 并跳过。自检 5/5：`--assert-check`。

### 生成器：用数据替代循环

```yaml
generate:
  - for_each:
      items: [minecraft:iron_ingot, minecraft:gold_ingot]
    as: metal
    recipes:
      "uniyaml:smelt_${metal.path}":
        type: minecraft:smelting
        ingredient: {item: "${metal}"}
        result: {id: minecraft:iron_ingot}

  - for_each:
      tag: c:ingots          # 数据源也可以是标签（来自注册表快照）
    recipes:
      "uniyaml:blast_${item.path}": ...
```

只做 `${变量}` / `${变量.path}` / `${变量.namespace}` 替换，禁止算术与方法调用（`UY049`）；展开后仍走正常 schema/契约/引用校验。真机：`Loaded 2831`（2816 + 15，其中 7 条来自 `c:ingots` 标签）。自检 4/4：`--generate-check`。

### 5 分钟：不读文档改一条配方（2026-11-15 实测）

验收标准：新玩家不读 README，只靠游戏第一次启动写出来的文件，5 分钟内改一条配方、看到编辑器补全/校验、并让游戏真正加载。

**游戏内路径**

1. 第一次启动后，`config/uniyaml/scripts/example.yaml` 已经是一份能跑的示例（注释里写了三步）：

   ```yaml
   recipes:
     uniyaml:quickstart_torch:
       type: minecraft:crafting_shapeless
       ingredients: [minecraft:coal, minecraft:stick]
       result: {item: minecraft:torch, count: 1}
   ```

2. 把 `count: 1` 改成 `4`，执行 `/uniyaml reload`；
3. 工作台里 1 煤 + 1 木棍，得到的就是 4 个火把。

文件里还留了一段注释掉的「覆盖原版配方」写法（`minecraft:torch`），想改已有配方时去掉 `#` 即可。

真机（全新 config、零脚本）：`Loaded 1290 recipes` → 启动后重载 `Loaded 1291 recipes`。

**编辑器路径（补全 + 校验）**

1. `.\tools\vscode.ps1` 装扩展；
2. VS Code 打开游戏目录（`%APPDATA%\.minecraft`），打开 `config/uniyaml/scripts/example.yaml`；
3. 扩展按文件路径推出实例根，再从 `mods\uniyaml-*.jar` 启动语言服务器——**不用填 classpath**
   （mod jar 内嵌了 SnakeYAML 和 LSP 类）。

实测：单 jar 启动 LSP，`initialize` / 诊断 / 配方类型补全 / 指令补全 4/4（`tools\lsp-jar-check.ps1`）。

**可重复验收**

```powershell
.\tools\five-minute.ps1
```

它只做"新手会做的事"：写脚手架 → 改一个数字 → 离线 lint + `--emit` → 单 jar LSP；6 项断言，工具耗时约 4 秒。

**还差什么才叫真的 5 分钟**

| 环节 | 现状 |
| --- | --- |
| 游戏内改配方 | ✅ 零文档可完成（脚手架自带三步注释） |
| 编辑器补全/校验 | ✅ 装一个扩展即可；语言服务器零配置 |
| 依赖 | ⚠️ 需要 VS Code；需要 `java` 在 PATH（或设置 `uniyaml.javaPath`） |
| 扩展分发 | ⚠️ 目前是脚本安装/复制安装，还没打 `.vsix` 上市场 |

### 在 VS Code 里使用（LSP）

YAML 的作者基本都在 VS Code 里写，所以反馈必须进编辑器，而不是只躺在终端和游戏日志里。

架构很薄：`com.uniyaml.core`（纯 Java）→ **语言服务器**（JSON-RPC over stdio）→ 零依赖 VS Code 扩展。

提供：

| 能力 | 说明 |
| --- | --- |
| 诊断 | 行列级 `UY0xx`，含契约校验（UY038/UY003）与拓扑影响（UY042/UY043） |
| 补全 | 顶层指令 + 文档（来自指令注册表，单一事实来源） |
| 拓扑反馈 | 删除配方导致物品失去唯一来源时，警告挂在**那行 YAML** 上 |
| 快速修复 | UY042 → 一键写 `allow_orphans: true`；UY043 → 一键写 `topology.allowed_cycles` |

构建与冒烟测试：

```powershell
.\tools\lsp-build.ps1     # 编译到 x-lint\lsp-classes
.\tools\lsp-check.ps1     # 启动服务器、发 initialize/didOpen、校验 UY002
```

```
initialize response : OK
diagnostics (UY002): OK
```

接入 VS Code（零配置）：

```powershell
.\tools\vscode.ps1        # 复制扩展到 %USERPROFILE%\.vscode\extensions\uniyaml-0.1.0
```

扩展的查找顺序：`uniyaml.lspClasspath`（显式）→ `uniyaml.serverJar` → 自动在
`<实例>/mods`、`<工作区>/mods`、`%APPDATA%\.minecraft\mods` 里找 `uniyaml-*.jar`；
`uniyaml.root` 留空时会从文件路径里的 `/config/uniyaml/` 反推实例根。
找不到 jar 时会弹「选择 jar 文件」。开发期仍可用 `-Dev` 从源码启动（需要 `lsp-build.ps1` 的 classpath）。

然后打开 `config/uniyaml/` 下的 YAML（或 `*.uyaml`），诊断会实时出现。

**为什么不直接发 JSON Schema**：Schema 能给补全和类型校验，但给不了"你刚删的这条配方让 3 个物品失去来源""这次新增形成了循环（是否设计意图？）"这类**跨文件、跨数据快照**的分析。LSP 才能把这类结果挂到正确的位置上。

### 契约闭环：自动生成 → 编译期校验（2026-11-14）

`config/uniyaml/probe.txt` 写 `auto`，服务端启动时会：

1. 扫描**所有数据包里的真实配方 JSON**（含其他模组），按 `type` 分组收集字段名与**真实取值**；
2. 用 `Recipe.CONDITIONAL_CODEC` 逐类型实测必填/可选字段；
3. 写出 `config/uniyaml/contracts/auto-*.json`（标准契约格式，`tier: auto`）。

与 Create 6.0.10 一起跑的真实结果：**40 个类型（17 Create + 23 原版）、103 个字段、58 个必填**。样例：

```json
{"id": "create:crushing",
 "fields": [{"name":"results","shape":"array","required":true},
            {"name":"ingredients","shape":"array","required":true},
            {"name":"processing_time","shape":"number","required":false}]}
```

契约随即**参与校验**：

```
warning[UY020]: 配方类型 `create:crushing` 未内置，按自动契约校验（3 个字段）
warning[UY038]: 契约里没有字段 `ingredientz`     = 提示: 契约字段: results, ingredients, processing_time
error[UY003]: 配方 `uniyaml:crush_typo` 缺少契约要求的必填字段 `ingredients`
```

离线与运行时同源：

```powershell
.\tools\lint.ps1 --contracts-dir config\uniyaml\contracts examples\scripts
```

**校准过程（三轮真机）**：第一轮 40 文件 0 字段（DFU 1.21.1 文案是 `No key X in MapLike`，不是
`Missing required field: X`）→ 修 `OracleMessage`；第二轮两个类型爆到 32 字段（嵌套 codec 的
`tag` 被当顶层必填）→ 加"同名仍缺失就放弃"守卫；第三轮得到 103 个可信字段。

### 模组共存验证：和 Create 一起跑（2026-11-14）

共存验证用真实大型模组做外部输入，而不是自造场景。Create 的 maven（`maven.createmod.net`）可达，
依赖通过 `-PwithCreate` 按需加入开发运行时，默认构建不受影响：

```powershell
.\gradlew.bat runServer -PwithCreate
```

真机结果：

```
Create 6.0.10 initializing! Commit hash: ac0c444...
Loaded 2816 recipes          ← 原版 1290 + Create 1526
Loaded 2819 recipes          ← 追加重载后 + 我们生成的 3 条
UniYAML: 移除 1526 条配方（原 2819 条，剩余 1293 条）
```

`recipe_remove: [{mod: create}]` 精确移除了 Create 的全部 1526 条配方，剩下 1290 原版 + 3 条自生成，
**没有 Mixin 冲突、没有异常**。这证明了三件事同时成立：

1. 我们的虚拟包与真实模组的包可以共存且优先级正确；
2. 配方过滤在跨模组场景下按命名空间精确工作；
3. 追加重载机制在重型模组环境下依然可靠。

## 下一步

1. **Fabric 世界生成接线**：现在 `worldgen:` 只自动接 NeoForge 的 `neoforge:add_features`；
   Fabric 上会明确告警但不会生成矿石。补一个 Fabric 侧桥，或把 `biomes: false` 的迁移路径做成一键命令。
2. **战利品表进阶**：`append`（往原版箱子表追加而不是覆盖）、条件简写、多池权重简写。
3. **世界生成更多形状**：树/植被/喷泉等（按 `type` 分派），目前只支持 `ore`。
4. **发布准备**：打包、元数据、license、发布说明。

## 许可证

本项目使用 MIT，见 [LICENSE](LICENSE)。

第三方组件与数据（SnakeYAML、pinyin-data、Unicode Unihan）的许可证和归属见
[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)，合规审计记录见
[docs/license-audit.md](docs/license-audit.md)。

## 英文模式与 I18N 检查

界面语言默认跟随**游戏语言**（实例根目录 `options.txt` 的 `lang:`），其次是 VS Code 的
`uniyaml.locale` 设置（`auto` / `en` / `zh-cn`），最后才是系统语言。LSP、CLI、游戏内命令与
诊断用同一份文案；物品/方块的显示名也用同一种语言，不会出现"英文界面 + 中文物品名"。

```powershell
# 英文模式下审计用户可见文案（0 才算通过）
node tools/i18n-audit.js

# 三个运行时面 + 扩展
java -Duniyaml.lang=en -cp "x-lint\classes;.tools\snakeyaml-2.2.jar" `
     com.uniyaml.cli.LintMain examples\scripts        # 诊断/CLI：745 行，0 行中文
java -Duniyaml.lang=en ... com.uniyaml.cli.LintMain --schema        # JSON Schema：0 行中文
java -Duniyaml.lang=en ... com.uniyaml.cli.LintMain --contracts-report  # 契约报告：0 行中文
$env:UNIYAML_LSP_LANG='en'; node tools/lsp-context-probe.js        # 补全/hover：0 处中文
```

`tools/i18n-audit.js` 的三项门禁（lint / `--schema` / 扩展）必须为 0；Java 里由 helper 拼出来的
消息（如 `Fields.fail`、`Diagnostic.error` 的参数）在 `Diagnostic` 构造器里统一翻译，
静态扫描会单独记为 backlog，不计入门禁。

**范围边界**：门禁覆盖用户可见的运行时文案（诊断、CLI 结果、JSON Schema、契约报告、
扩展、LSP 补全/hover）。`LintMain` 里 30 多个 `--*-check` 自检断言标签属于开发者回归输出，
仍保持中文，不参与门禁。

## 发布前的性能与安全

1.21.1 NeoForge 是当前发布目标；性能与代码安全审计（含已修问题与可复跑命令）见
[docs/security-perf.md](docs/security-perf.md)。

预编译（不启客户端、结论映射回脚本行、日志直达控制台）见 [docs/precompile.md](docs/precompile.md)。

复合方块的 blockstate 变体表由本地代码生成，仓库和 jar 不再包含任何原版
blockstate 资源；第三方 mod 的配方/数据只在运行时从本机快照生成，不随包分发。