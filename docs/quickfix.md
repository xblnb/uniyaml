# 快速修复（Quick Fix）

光标放在波浪线上按 `Ctrl+.`（或灯泡菜单）即可看到修复项。修复是纯文本编辑，由本地 LSP
根据诊断码和原文生成，不依赖游戏。

## 覆盖范围

| 诊断 | 修复 |
| --- | --- |
| `UY025` 数据包路径不合法 | 补成 `data/<ns>/<目录>/<name>.json` |
| `UY090` 数据包形状不对 | 补 `criteria` / `pools` / `values` / `function` / `type` 骨架 |
| `UY092` 标签引用不存在 | 改成注册表里最接近的 id（编辑距离） |
| `UY040` 物品/方块 id 不存在 | 改成最接近的 id |
| `UY003` 缺少必填字段 | 按字段补 `ingredients` / `results` / `result` / `key` / `pattern` 等骨架 |
| `UY024` 原料映射缺 item/tag | 把值包成 `{item: ...}` 或 `{tag: ...}` |
| `UY006` 枚举值非法 | 改成提示里的第一个合法值 |
| `UY026` 值类型不支持 | 加引号按字符串处理 |
| `UY038` 未知字段 | 删除该行 |
| `UY008` 重复的顶层指令（如第二个 `recipes:`） | 删除重复行，子项并入上一处 |
| `UY042` 孤立配方 | 标记 `allow_orphans: true` |
| `UY043` 循环依赖 | 写入 `topology.allowed_cycles` |

## 示例

```yaml
datapack:
  advancement/broken:
    display: {title: x}      # ← 缺 criteria，Ctrl+. → 添加 criteria
  tags/item/broken:
    values: [minecraft:diamon]   # ← Ctrl+. → 改为 minecraft:diamond
```

修复只做"能确定的最小改动"：不猜业务意图，不自动编造物品 id（最近似匹配有编辑距离上限）。

## UY110：创建缺失的 include 文件

`!include ./foo.yaml` / `extends: ./foo.yaml` 指向不存在的文件时，Quick Fix 会提供：

- 创建文件 `./foo.yaml`；
- 在目标位置生成一个空 YAML（带注释头）；
- 自动打开新文件，方便继续补内容。
## UY028：跨文件重复 id

诊断会提示“重命名这个声明”，执行后直接在当前位置触发 VS Code 的 Rename 流程，
不会擅自替你改其他文件。