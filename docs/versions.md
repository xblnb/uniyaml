# 版本支持：1.20.1 与 1.21.1

UniYAML 的目标是 **3 个加载器 × 2 个版本**（NeoForge / Fabric / Forge × 1.20.1 / 1.21.1）。
本文只讲**数据包语法差异**——那部分由 `com.uniyaml.core.McVersion` 统一决定；
加载器差异见 [loaders.md](loaders.md)。

## 一句话

同一份 YAML，换一个目标版本，产出的数据包**目录名、物品栈字段、包格式号**都会跟着变；
校验、补全、诊断用的仍是同一套规则。

```powershell
.\tools\lint.ps1 --target 1.20.1 --emit build\datapack-1.20.1 examples\scripts
.\tools\lint.ps1 --version-check        # 两个版本的差异自检
```

## 差异表

| 项 | 1.20.1 | 1.21.1 | 代码位置 |
| --- | --- | --- | --- |
| 数据包格式 | 15 | 48 | `McVersion.dataPackFormat()` |
| 资源包格式 | 15 | 34 | `McVersion.resourcePackFormat()` |
| `pack.mcmeta` | 只有 `pack_format` | 另有 `supported_formats: {34..48}` | `PackMeta` |
| 配方目录 | `recipes/` | `recipe/` | `McVersion.dir("recipe")` |
| 进度目录 | `advancements/` | `advancement/` | `McVersion.dir("advancement")` |
| 战利品目录 | `loot_tables/` | `loot_table/` | `McVersion.dir("loot_table")` |
| 谓词 / 物品修饰器 / 函数 | `predicates/` `item_modifiers/` `functions/` | `predicate/` `item_modifier/` `function/` | 同上 |
| 标签目录 | `tags/items/` `tags/blocks/` `tags/fluids/` `tags/entity_types/` | `tags/item/` `tags/block/` `tags/fluid/` `tags/entity_type/` | `McVersion.tagKind(...)` |
| 物品栈 id 字段 | `{"item": "minecraft:stone"}` | `{"id": "minecraft:stone"}` | `McVersion.stackKey()` |
| 战利品 `random_sequence` | 不写（保守） | 写 | `McVersion.writesRandomSequence()` |
| 数据驱动附魔 | 没有这个注册表 | `enchantment/` | 用 `datapack:` 写会原样透传，游戏侧忽略 |

`worldgen/`、`dimension/`、`damage_type/`、`structure/` 这些在两版里路径一致，不做改写。

## 为什么"物品栈字段"要专门处理

1.20.5 把 `ItemStack` 的 codec 从 `{"item": ..., "count": ...}` 换成了
`{"id": ..., "count": ..., "components": {...}}`。受影响的产物不只是配方：

- 配方 `result` / `results[]`；
- 进度 `display.icon`；
- 模组配方简写（`assembly:`、`results:` 等，`RecipeSugar` 里统一走 `stackResult()`）。

输入侧的 `{"item": ...}` / `{"tag": ...}` 在两版里**没有变**，所以原料写法不用改。

## `datapack:` 直写时的路径改写

用户可能照 1.20.1 的资料写 `loot_tables/`，也可能照 1.21 写 `loot_table/`。
两种写法都接受，产物按**目标版本**落盘：

| 输入（简写或完整路径） | 产物（1.21.1） | 产物（1.20.1） |
| --- | --- | --- |
| `loot_table/blocks/x` | `data/<ns>/loot_table/blocks/x.json` | `data/<ns>/loot_tables/blocks/x.json` |
| `loot_tables/blocks/x` | `data/<ns>/loot_table/blocks/x.json` | `data/<ns>/loot_tables/blocks/x.json` |
| `tags/item/x` 或 `tags/items/x` | `…/tags/item/x.json` | `…/tags/items/x.json` |

实现是 `DatapackSchema.adaptPath()`：`data/<ns>/<dir>/…` 的目录段按目标版本改写；
`assets/` 一律不动（资源包目录两版相同）。

## 游戏内怎么定版本

平台入口调用 `CommonHooks.detectTargetVersion()`，从
`SharedConstants.getCurrentVersion().getName()` 读出真实版本；认不出来就保持默认 1.21.1。
所以**同一个 jar 不会跨版本乱用语法**——1.20.1 上跑出来的就是 1.20.1 的目录名。

## 自检

`--version-check` 用同一份最小脚本在两个目标下各编译一次，断言：

```
[1.20.1] 4 个文件
  [OK]   配方目录 recipes/         [OK]   产物字段用 item
  [OK]   进度目录 advancements/     [OK]   数据包格式 15
  [OK]   战利品目录 loot_tables/    [OK]   不写 supported_formats
  [OK]   标签目录 tags/items/
[1.21.1] 4 个文件
  …（单数目录 / id / 48 / supported_formats）
[OK]   1.20.1 下 1.21 简写被改成复数
[OK]   1.21.1 下 1.20 简写被改成单数
```

端到端等价验证：`--emit` 两个版本后文件**集合完全相同**（71 个），
只有目录名与物品栈字段不同——这保证"不支持某个版本"不会静默变成"少写几个文件"。

## 运行环境

| 版本 | 编译 | 运行 |
| --- | --- | --- |
| 1.21.1 | Java 21 | Java 21 |
| 1.20.1 | Java 21（源码用了 pattern switch / record） | Java 21（Minecraft 1.20.1 在 Java 21 上可运行） |
