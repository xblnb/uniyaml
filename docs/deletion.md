# 删除替代语义（Delete, or rather un-source it）

方块、物品、实体在注册表里是**冻结**的：数据包和模组都删不掉它们，KubeJS 也删不掉。能做的是
"断源"——让它们不再被获得、不再掉落、不再匹配、不再出现在配方里。UniYAML 用三个已有指令覆盖：

| 想达到的效果 | 写法 | 下落 |
| --- | --- | --- |
| 移除某个配方 | `recipe_remove: [{id: minecraft:torch}]` | 运行时移除（`/reload` 后仍然生效） |
| 清空某个标签 | `tags: {block: {minecraft:stone: {replace: true, add: [...]}}}` | `data/<ns>/tags/block/...json` |
| 让方块不掉落 | `loot: {minecraft:stone: {table: {type: minecraft:block, pools: []}}}` | `data/minecraft/loot_table/blocks/stone.json` |
| 移除一组配方 | `recipe_remove: [{output: create:zinc_ingot}, {mod: create}]` | 运行时按条件移除 |

```yaml
recipe_remove:
  - id: minecraft:torch

tags:
  block:
    minecraft:stone:
      replace: true
      add: [minecraft:needs_iron_tool]

loot:
  minecraft:stone:
    table:
      type: minecraft:block
      pools: []
```

## 做不到的

- **真正删除**注册项（方块/物品/实体）：不可能，注册表在游戏启动前就冻结了；
- **从创造模式物品栏隐藏**某个原版/模组物品：NeoForge 的 `BuildCreativeModeTabContentsEvent`
  没提供删除 API，目前没有可靠做法，不做"假隐藏"；
- **删除方块实体/实体行为**：那是代码；本项目的边界是不做任意代码注入（mixin 只用于读取时拦截，
  见 [patches.md](patches.md)）。

## 为什么不做 `delete:` 指令

`delete:` 听起来像能删东西，实际只能做上面三件事的组合；再加一个顶层指令只会让"删不掉"的
误解更深。**用现有的三个指令组合，语义就是真实的**：配方移除了、标签清空了、掉落空了，
玩家就再也拿不到它。
