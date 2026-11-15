# 原生数据包：路径简写、校验、补全与高亮

`datapack:` 指令把任意数据包 JSON 写进 YAML。YAML 是 JSON 的超集，所以原版 JSON 能原样粘贴；
同时支持锚点、`<<` 合并键、注释。

## 1. 路径简写

```yaml
datapack:
  namespace: mymod                 # 可选，默认 uniyaml
  advancement/root:                # data/mymod/advancement/root.json
    display: {title: 红宝石, icon: {id: mymod:ruby}}
    criteria:
      has_ruby:
        trigger: minecraft:inventory_changed

  loot_table/blocks/ruby_ore:      # data/mymod/loot_table/blocks/ruby_ore.json
    pools:
      - rolls: 1
        entries:
          - {type: minecraft:item, name: mymod:ruby}

  tags/item/ruby:                  # data/mymod/tags/item/ruby.json
    values: [mymod:ruby, minecraft:diamond]
```

也可以写完整路径 `data/mymod/...json`，或带命名空间前缀 `othermod:advancement/x`。
可识别目录见 `DatapackSchema.DIRECTORIES`（advancement、loot_table、recipe、tags/*、
predicate、item_modifier、function、worldgen/*、dimension、damage_type、enchantment 等）。

## 2. 校验（本地）

| 码 | 级别 | 内容 |
| --- | --- | --- |
| `UY025` | error | 路径不合法（含可用目录提示） |
| `UY026` | error | 值类型不支持（例如 YAML 日期） |
| `UY027` | error | 合并键写错 |
| `UY090` | error / warning | 目录对应的 JSON 形状不对 |
| `UY092` | warning | 标签里的物品/方块/流体不在注册表快照里 |

当前做了这些形状检查：

- `advancement`：必须有非空 `criteria`，每个 criterion 要有字符串 `trigger`；
- `loot_table`：必须有非空 `pools`，每个 pool 要有 `entries`，entry 要有 `type`；
- `tags/*`：必须有数组 `values`；`tags/item|block|fluid` 会对照 `registry.json`；
- `item_modifier`：必须有 `function`；
- `recipe`：必须有 `type`；
- `predicate`：必须是对象。

未知目录不做猜测：简写只认已知目录，完整 `data/...` 路径原样透传（给模组自定义注册表留口）。

## 3. 补全

- `datapack:` 下一层：所有目录简写（`advancement/`、`loot_table/` …）+ `namespace:`；
- 目录内：常用字段（`criteria`、`display`、`pools`、`values`、`replace`…）；
- `name:` / `item:` / `id:` / `icon:` 以及 `tags/*` 的 `values` 列表：物品 / 方块 / 流体 id
  （中文名、拼音、`#tag` 都可用）。

## 4. 语法高亮

LSP 提供语义高亮（`textDocument/semanticTokens/full`），在当前配色上区分：

- 命名空间 id（`minecraft:glass`、`create:chocolate`）→ `namespace`
- 标签（`#minecraft:planks`）→ `namespace`
- 键 → `property`
- 数字 → `number`
- `type:` 的类型 id → `keyword`

YAML 本身的结构高亮仍由 VS Code 的 YAML 语法提供，语义高亮只做"值"这一层的补充。
