# 组合：include / 变量 / 深层合并

三个能力都在编译前由 `ScriptResolver` 处理，游戏内与 CLI/LSP 走同一条链路。

## 1. `!include` 跨文件引用

```yaml
# main.yaml
recipes: !include ./fragments/recipes.yaml
```

```yaml
# 整个文件就是一个片段
!include ./database/prod.yaml
```

- 路径相对**当前文件**，支持 `./`、`../`、绝对路径；
- 可省略 `.yaml` / `.yml`；
- 递归展开，最多 32 层；
- 循环引用报 `UY111`，文件不存在报 `UY110`；
- include 的内容会保留它自己文件里的行列位置，报错仍指向真正出错的文件。

## 2. 变量插值

```yaml
vars:
  metal: minecraft:iron_ingot
  amount: 3

recipes:
  uniyaml:metal_block:
    type: minecraft:crafting_shapeless
    ingredients: [minecraft:cobblestone]
    result:
      item: "${metal}"
      count: ${amount}
```

支持：

| 写法 | 说明 |
| --- | --- |
| `${VAR}` | 变量 |
| `${VAR:-fallback}` | 未定义/空时用默认值 |
| `{{ VAR }}` | 同上（模板风格） |
| `{{ VAR | default("fallback") }}` | 模板风格默认值 |
| `$${VAR}` | 转义，输出字面量 `${VAR}` |
| `${env.HOME}` | 读取环境变量（`env` 是内置映射） |
| `${file}` / `${dir}` | 当前文件名 / 目录 |

**类型保留**：整串正好是一个占位符时保留变量类型；嵌在字符串里则转成文本。

**作用域**：继承变量 < 当前文件 `vars:` < 内置 `file/dir/env`。  
include 继承父文件作用域；被 include 文件自己的 `vars` 只作用于它内部。

未定义且没有默认值报 `UY113`，不会静默变成空串。

## 3. 深层合并（配置继承）

```yaml
# base.yaml
vars:
  material: minecraft:stone
recipes:
  uniyaml:tool:
    type: minecraft:crafting_shapeless
    ingredients: [minecraft:cobblestone]
    result:
      item: ${material}
      count: 1
```

```yaml
# prod.yaml
extends: ./base.yaml
recipes:
  uniyaml:tool:
    result:
      count: 4
```

结果：`type`、`ingredients`、`result.item` 来自基线，`result.count` 被覆盖。

规则：

- 同键且两边都是映射 → 递归合并；
- 列表/标量 → 后者覆盖；
- `extends` 可以是路径或路径列表，按顺序合并；
- 基线找不到报 `UY110`，extends 循环报 `UY114`。

## 4. 自检

```powershell
.\tools\lint.ps1 --registry demo\instance\config\uniyaml\registry.json x-lint\resolve\child2.yaml
```

真实用例见 `x-lint/resolve/`（include、递归、变量、默认值、深层合并、循环、缺失文件）。
