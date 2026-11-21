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

### 2.1 与运行时模板的边界（很重要）

`${...}` 有两个解析时机，别混：

| 写法 | 解析者 | 时机 |
| --- | --- | --- |
| `${vars.x}` / `${pvar.x}` | 事件层（`Templates.render`） | 游戏内，按存档数据，未赋值按 0 |
| `${player.name}` 等事件属性 | 事件层 | 游戏内，按当前上下文 |
| `${my_var}` | 编译期（本节的作用域） | 编译时，未定义 = `UY113` |

因此：

- `on:` 整棵子树**不做**文件变量插值——那里的 `${...}` 属于运行时模板，
  由 `EventCompiler` 的 `UY037` 按事件定义校验，写错属性名会精确报错；
- `vars.` / `pvar.` 前缀在任何位置都不判“未定义”（与条件表达式里
  `vars.x` 未声明按 0 的规则一致）；
- 反过来说，想在事件文本里插文件变量是不行的：请把它写进
  `vars:` 后改用 `${vars.x}`，或在生成器里展开。

> 这条边界曾经踩过：插值层先跑，把 `${player.name}` 判成 `UY113`，
> 而错误会让整份脚本不生效——事件静默消失。回归用例在 `--vars` 自检里。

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
