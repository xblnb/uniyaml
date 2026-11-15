# 特殊配方：把数据包写短

像 Create 序列装配、自然灵气树仪式、工业先锋化学溶解室这类配方，本质都是**数据包 JSON**。
YAML 本来就能原样写 JSON，但字段名、对象包裹、字符串转义会劝退新手。这一层做的是**展开**，
不是新格式：写短的 YAML → 编译成标准数据包 JSON，游戏看到的完全是原版格式。

## 1. 机械动力序列装配：`assembly:`

```yaml
recipes:
  uniyaml:precision_mechanism_from_gold:
    assembly:
      input: minecraft:gold_ingot
      transitional: create:incomplete_precision_mechanism
      loops: 2
      results:
        - {item: create:precision_mechanism, chance: 1.0}
        - {item: minecraft:gold_nugget, chance: 0.5}
      steps:
        - deploying: {with: create:cogwheel}
        - filling: {fluid: minecraft:water, amount: 250}
        - pressing: {}
```

编译成：

```json
{
  "type": "create:sequenced_assembly",
  "ingredient": {"item": "minecraft:gold_ingot"},
  "transitional_item": {"id": "create:incomplete_precision_mechanism"},
  "loops": 2,
  "sequence": [
    {"type": "create:deploying",
     "ingredients": [{"item": "create:incomplete_precision_mechanism"}, {"item": "create:cogwheel"}],
     "results": [{"id": "create:incomplete_precision_mechanism"}]},
    {"type": "create:filling",
     "ingredients": [{"item": "create:incomplete_precision_mechanism"},
                     {"type": "neoforge:single", "fluid": "minecraft:water", "amount": 250}],
     "results": [{"id": "create:incomplete_precision_mechanism"}]},
    {"type": "create:pressing",
     "ingredients": [{"item": "create:incomplete_precision_mechanism"}],
     "results": [{"id": "create:incomplete_precision_mechanism"}]}
  ],
  "results": [{"id": "create:precision_mechanism", "chance": 1.0},
              {"id": "minecraft:gold_nugget", "chance": 0.5}]
}
```

规则：

- `transitional` 自动成为每一步的第一个原料和产出；
- `steps` 每项是"单键映射"，键就是步骤类型（`deploying` / `filling` / `pressing` / `emptying` / `spouting` / `cutting` / `milling` …），前缀 `create:` 自动补；
- `deploying` 用 `with: 物品`（也接受 `item:` / `tag:` / 列表）；
- `filling` / `emptying` / `spouting` 用 `fluid:` + 可选 `amount:`（默认 1000），自动包成 NeoForge 的 single fluid 元素；
- `loops` 默认 1；`results` 省略时默认产出配方 id 的物品。

## 2. 任意模组配方：原料/产物简写

对**没有内置 schema 的类型**（`create:*`、`naturesaura:*`、`industrialforegoing:*` …），
写数据包字段时可以直接用简写：

| 简写 | 展开 |
| --- | --- |
| `minecraft:stone`（在 `ingredients` / `input` 列表里） | `{item: minecraft:stone}` |
| `"#minecraft:planks"` | `{tag: minecraft:planks}` |
| `{fluid: minecraft:water, amount: 1000}` | `{type: neoforge:single, fluid: ..., amount: ...}` |
| `output: minecraft:diamond` | `output: {item: minecraft:diamond}` |
| `sapling: minecraft:oak_sapling` | `sapling: {item: ...}` |
| `results: [minecraft:stick]` | `results: [{id: minecraft:stick}]` |

### 自然灵气 树仪式

```yaml
recipes:
  naturesaura:tree_ritual/nature_altar:
    type: naturesaura:tree_ritual
    ingredients:
      - create:creative_blaze_cake
      - create:precision_mechanism
      - naturesaura:token_joy
      - "#minecraft:planks"          # 标签
    sapling: minecraft:oak_sapling
    output: {item: naturesaura:nature_altar, count: 1}
    time: 100
```

### 工业先锋 化学溶解室

```yaml
recipes:
  industrialforegoing:dissolution_chamber/steel_casing:
    type: industrialforegoing:dissolution_chamber
    input:
      - powah:steel_energized
      - industrialforegoing:machine_frame_supreme
      - "#c:plates"
    inputFluid: '{FluidName:"industrialforegoing:ether_gas",Amount:100}'
    processingTime: 100
    output: {item: mekanism:steel_casing}
    outputFluid: ''
```

`inputFluid` 这类"字段里塞一段字符串 NBT"的写法没有做魔法推断：直接按字符串写，
引号用单引号包住即可。**不确定字段名时，用 `datapack:` 原样写仍然是最稳的**。

## 4. 任意模组的模板：按契约自动生成

契约（`config/uniyaml/contracts/auto-*.json`）里已经有每个配方类型的字段名、形状、
必填性和元素键，所以模板可以**自动生成**，不需要为每个模组手写：

```powershell
.\tools\lint.ps1 --recipe-templates config\uniyaml\templates
```

会按 `类型 -> 文件` 写出 40 份（以当前装了什么模组为准）：

```
templates/
├── index.md
├── create/
│   ├── crushing.yaml
│   ├── filling.yaml
│   └── ...
└── minecraft/
    ├── crafting_shaped.yaml
    └── ...
```

每个文件是一份**能通过校验**的配方骨架，复制到 `scripts/` 改值即可：

```yaml
# 自动生成：create:filling
# 契约字段: results, ingredients
recipes:
  uniyaml:template_create_filling:
    type: create:filling
    results:
      - id: minecraft:stone
    ingredients:
      - item: minecraft:stone
```

编辑器里等价的能力：写完 `type: <任意模组类型>` 后，在下一行补全会出现
「补全字段（<type>，按契约生成）」——选中后按契约把字段、数组元素键全部铺好，
Tab 依次填值。

模板不是硬编码的说明：每一项的文档由**本地数据**拼出来——

- 字段/必填来自契约（或内置 schema 的字段说明）；
- 「实例：`create:filling/chocolate_glazed_berries` → …」来自
  `config/uniyaml/recipes.json` 里该类型的真实配方；
- 文档里的 YAML 预览就是选中后会插入的内容（去掉 snippet 占位符）。

所以装了什么模组，就有什么模板和示例；没有装、或还没跑过服务端时，会明确写
"实例：无（启动服务端后生成）"，而不是编一个。

前提是契约存在：装好模组启动一次服务端，`probe.txt` 写 `auto`（默认）即可生成。
没有契约时只能退回"必填字段名"的简单骨架。

## 5. 边界

- 简写只对**未知类型**生效；原版 23 种类型仍走内置 schema（`pattern` / `key` / `result` 等）。
- 契约存在时（`contracts/auto-*.json`），字段名仍会被校验（UY038），简写不改变"字段是否存在"。
- `assembly` 是专用语法，不能再和 `type` / 其它字段混写。
- 所有产物都是标准 JSON，跨加载器一致；`neoforge:single` 流体元素是 NeoForge 格式，
  Fabric 上需要对应加载器的等价写法（用 `datapack:` 兜底）。
