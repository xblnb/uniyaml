# 战利品表与世界生成：两条新指令的边界

这两条指令解决的是同一个问题：**原版 JSON 太深，但常见的 80% 只需要几行 YAML**。
它们的共同原则是——简写负责常见情况，`table:` / 完整提供器负责剩余情况，绝不把用户锁死。

## `loot:`：战利品表

### 键与路径

| 键 | 生成路径 |
| --- | --- |
| `uniyaml:ruby_ore`（不带 `/`） | `data/uniyaml/loot_table/blocks/ruby_ore.json` |
| `uniyaml:chests/cache`（带 `/`） | `data/uniyaml/loot_table/chests/cache.json` |

这条规则让"方块掉落"零思考，同时保留覆盖任意原版表的路径（`minecraft:blocks/stone`、
`minecraft:chests/simple_dungeon`）。注意命名空间必须存在——原版表用 `minecraft:`。

### 两种写法（互斥）

```yaml
loot:
  uniyaml:ruby_ore:
    drops:                       # 简写：每一项是独立的一池（rolls = 1）
      - item: uniyaml:ruby
        count: 1..3
        fortune: true
        no_silk_touch: true
      - item: uniyaml:ruby_ore
        silk_touch_only: true
    type: minecraft:block        # 可选，默认 block
    random_sequence: uniyaml:ruby_ore   # 可选，默认等于表 id

  uniyaml:chests/cache:
    table:                       # 完整表：原样透传（YAML 写法，可用锚点）
      type: minecraft:chest
      pools: []
```

### 掉落项字段

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `item` / `tag` | id | 二选一；`tag` 条目默认 `expand: false`（从标签里选一个） |
| `count` | 整数 / `"1..3"` / `{min,max}` / `{type: ...}` | 生成 `set_count`；区间生成 `minecraft:uniform` |
| `chance` | 0–1 | 生成 `minecraft:random_chance` 条件 |
| `weight` | ≥1 | 同一池内多条目时才会影响结果（`drops` 是各自一池） |
| `fortune` | bool | `apply_bonus` + `uniform_bonus_count` |
| `smelt` | bool | `furnace_smelt`（自动烧炼） |
| `silk_touch_only` | bool | 仅精准采集：`match_tool` + `enchantments` 谓词 |
| `no_silk_touch` | bool | 仅非精准采集：`inverted` 包一层 |
| `explosion_decay` | bool | 默认 `block` 表为 true |
| `expand` | bool | 仅 `tag` 条目，是否展开成每个物品独立 |

**为什么 `drops` 每一项是一池**：这样"掉 A 且掉 B"是自然写法，不需要理解 alternatives。
要"多选一"，用 `table:` 写权重池——这是刻意的：两种语义不混在一个简写里。

### 阶段

数据期。`/uniyaml reload` 后原版 `ReloadableServerRegistries` 会重新解析并校验；
写错会在日志里出现 `Found loot table element validation problem in <id>`。

## `worldgen:`：世界生成（矿石）

### 时机：为什么必须重启

| 阶段 | 发生了什么 |
| --- | --- |
| 模组构造期 | 脚本编译；`worldgen` 文件放进虚拟数据包（本模组**提前**做） |
| `WorldLoader.load`（服务器构造前） | 原版读取 `worldgen/configured_feature`、`placed_feature`、`biome_modifier` |
| `ServerStartedEvent` | 本模组做常规全量重载（物品/配方/战利品表） |
| `/reload` | 原版只重读 `RegistryLayer.RELOADABLE`（含战利品表），**不重读 worldgen** |

所以：

- 改 `worldgen` → 必须重启；`/uniyaml reload` 会报 `UY064`；
- 重启也只影响**未生成区块**；
- 启动后会打一行注册表实况：`世界生成已装载 configured_feature 1/1、placed_feature 1/1`；
- 文件写错时原版只在启动日志里吐一条 `Couldn't parse element`，特征就静默消失——这行统计就是用来抓它的。

### 字段

```yaml
worldgen:
  uniyaml:ruby_ore:          # id 不能带 `/`（用作三份文件的文件名）
    ore:
      block: uniyaml:ruby_ore         # 必填：矿石方块
      size: 9                         # 矿脉大小 1–64，默认 9
      count: 4                        # 每区块尝试次数 1–64，默认 2
      height: {min: -16, max: 48}     # 必填：绝对 Y 均匀分布
      targets:                        # 可选：默认 stone + deepslate 两个标签
        - stone_ore_replaceables
        - {tag: deepslate_ore_replaceables, block: uniyaml:deepslate_ruby_ore}
      biomes: "#minecraft:is_overworld"   # 可选：字符串 / 列表 / false
      step: underground_ores              # 可选：Decoration 枚举名
      discard_chance_on_air_exposure: 0.0 # 可选
```

- `targets` 的字符串会补 `minecraft:` 前缀；写 `{tag, block}` 可给深板岩变体单独的方块；
- `height` 写 `{min,max}` 生成 `minecraft:uniform`；写带 `type` 的映射（如
  `{type: minecraft:trapezoid, min_inclusive: {above_bottom: -64}, ...}`）原样透传；
- `biomes: false` 只生成 configured/placed，不生成 biome_modifier（自己用 `datapack:` 接线）。

### 加载器差异（必须知道）

`biome_modifier` 里的 `neoforge:add_features` 是 **NeoForge** 的注册表，Fabric 不读。
因此 Fabric 上：

- 特征会正常生成、进注册表；
- 但不会自动加入生物群系 → **矿石不会生成**；
- 启动日志会明确警告，而不是静默失败。

要在 Fabric 上生效，把 `biomes` 设为 `false`，再用 Fabric 侧的手段（代码或你自己的
数据包方案）把 placed_feature 加进生物群系。

## 错误码

| 码 | 含义 |
| --- | --- |
| `UY064` | 世界生成定义与启动时不一致，需要重启 |
| `UY070` | 战利品表 id 非法 |
| `UY071` | `drops` / `table` 形状错误（混用、缺失、类型） |
| `UY072` | 掉落项的 `item` / `tag` 缺失或同时给出 |
| `UY073` | `count` 写法或区间非法 |
| `UY074` | `chance` / `weight` / 布尔选项非法 |
| `UY080` | 世界生成 id 非法 |
| `UY081` | 缺少 `ore` 或结构不是映射 |
| `UY082` | `block` / `size` / `count` / `targets` / discard 非法 |
| `UY083` | `height` 缺失或区间非法 |
| `UY084` | `biomes` / `step` 非法 |

## 自检

```powershell
.\tools\lint.ps1 --loot-check
.\tools\lint.ps1 --worldgen-check
```


## 在已有战利品表上追加（NeoForge GLM）

```yaml
loot:
  modify:
    minecraft:blocks/stone:
      drops:
        - item: minecraft:diamond
          chance: 0.1
          conditions:
            - tool: "#minecraft:pickaxes"
```

会生成三份文件：

- `data/uniyaml/loot_table/modify/<slug>.json`：追加用的子表；
- `data/uniyaml/loot_modifiers/<slug>.json`：`neoforge:add_table` 修饰；
- `data/neoforge/loot_modifiers/global_loot_modifiers.json`：把修饰挂到全局。

条件里用 `neoforge:loot_table_id` 匹配目标表；这是 NeoForge 的能力，Fabric 上需要对应的全局修饰实现。
## 修改已有表的结构（remove / replace / rolls）

```yaml
loot:
  modify:
    minecraft:blocks/stone:
      remove:
        - minecraft:cobblestone
      replace:
        minecraft:flint: minecraft:emerald
      rolls: 2
      drops:
        - item: minecraft:diamond
```

- 需要启动一次服务端生成 `universe.json`（里面有原表 JSON）；
- `remove` 删条目（支持 `#tag`），`replace` 换条目 id，`rolls` 改每个池的 rolls；
- 产出是同路径的完整替换表，而不是 GLM 追加；
- 没匹配到任何条目时给 `UY095` 警告。