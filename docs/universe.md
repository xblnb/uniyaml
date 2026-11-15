# universe.json：启动后的一份"全量世界快照"

启动一次服务端后，UniYAML 会在 `config/uniyaml/universe.json` 写一份文件，把
**目前编辑器还没利用、但补全/校验/分析需要**的数据集中到一个 JSON 里。

## 内容

| 字段 | 内容 | 用途 |
| --- | --- | --- |
| `meta` | 游戏版本、加载器、导出时间 | 判断快照是否过期 |
| `registries` | 所有动态注册表的 id（附魔、属性、效果、伤害类型、生物群系、结构、维度、世界生成…），实测 130 个 | 跨注册表补全与引用校验 |
| `loot_tables` | 战利品表 id → 原始 JSON（实测 1818 张） | 后续做"真正修改已有表"、掉落预览 |
| `files.advancement` | 进度 id 清单 | `parent` 补全与校验 |
| `files.function` | 函数 id 清单 | 奖励函数引用校验 |
| `files.structure` | 结构 id 清单 | 结构引用 |

文件可能到 MB 级（Create 环境约 2.1 MB），只在启动时写一次；编辑器按 mtime 懒加载。

## 编辑器里已经用上的地方

| 你写的键 | 补全来源 |
| --- | --- |
| `attribute:` | `registries.attribute`（如 `minecraft:generic.max_health`） |
| `enchantment:` | `registries.enchantment` |
| `effect:` / `mob_effect:` | `registries.mob_effect` |
| `damage_type:` | `registries.damage_type` |
| `biome:` | `registries.biome` |
| `structure:` | `registries.structure` |
| `parent:` | `files.advancement` |
| `loot_table:` / `table:` | `loot_tables` |

引用不在快照里时给 `UY093` 警告（例如父进度写错、附魔 id 写错、属性 id 写错），
提示里会说明"启动一次服务端刷新 universe.json"。

## 刷新时机

- 装/删模组、改数据包、换游戏版本后重新启动一次服务端；
- 客户端本地化的显示名仍由 `names.<locale>.json` 负责，不在这个文件里；
- 纹理/模型/语言键属于客户端资源，后续会单独从客户端导出。

## 为什么集中成一个文件

编辑器只需要监听一个文件的 mtime，一次解析就能同时服务补全、引用校验和后续的
战利品表分析；不必为每种注册表各开一个文件、各写一套加载代码。

## 客户端快照（client.json）

客户端启动时额外写 `config/uniyaml/client.json`：

- `textures`：`minecraft:item/stone` 这类纹理 id；
- `models`：`minecraft:item/generated` 这类模型 id；
- `sounds`：声音 id。

编辑器据此补全 `texture:` / `model:` / `sound:`，并在资源不存在时报 `UY096`。
这份文件只有启动过客户端才有；服务端环境会自动跳过相关校验。