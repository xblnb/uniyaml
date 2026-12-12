# 编译期函数：让 YAML 有参数，但不变成程序

YAML 最大的问题不是嵌套，是**重复**：六级机器只是尺寸不同，十个配方只是 id 不同。写十遍
数据是体力活，写一段代码去生成又会把 `data` 变成 `program`——补全、诊断、补丁、快照全部
失效。

UniYAML 的做法是：**一组封闭的纯函数，在编译期求值**。

```yaml
vars:
  radius: 4
  tag: rune

structures:
  uniyaml:${tag}_circle:
    controller: uniyaml:rune_altar
    layers:
      - "${ring(radius, 'R', 1, 'A')}"  # 9x9 方环，center 把祭坛放进正中
    palette:
      R: "#uniyaml:rune_stones"
      A: uniyaml:rune_altar
    anchor: [4, 0, 4]
```

## 语法

调用写在现有的 `${...}` 里，和变量共用同一套解析：

| 写法 | 结果 |
| --- | --- |
| `${VAR}` | 变量（原有行为） |
| `${name(arg, ...)}` | 函数调用 |
| `${upper("ab")}-dust` | 调用的结果拼进更长的字符串 |
| `${ring(2, 'R')}` | 整个值就是调用的结果，保留类型（这里是字符串列表） |
| `$${upper("x")}` | 转义：原样输出 `${upper("x")}` |

规则：

- **参数必须编译期可知**：字面量、`vars:` 的值，或者另一个调用；
- 字符串用单引号或双引号，**没有转义**——需要引号时换另一种引号；
- 整数、`true`/`false` 直接写；列表用 `["a", "b"]`；
- 嵌套最多 3 层；
- 求值发生在**类型校验之前**，算出来的值照样过 schema 校验，所以 `${...}` 不是绕开检查的
  后门。

## 内置函数

| 函数 | 参数 | 返回 | 说明 |
| --- | --- | --- | --- |
| `upper(text)` | 字符串 | 字符串 | 全大写 |
| `lower(text)` | 字符串 | 字符串 | 全小写 |
| `replace(text, from, to)` | 字符串 | 字符串 | 替换全部子串 |
| `pad(text, width, fill?)` | 字符串, 整数 1..256, 字符串 | 字符串 | 右侧补齐（超长不变） |
| `join(values, separator?)` | 字符串列表, 字符串 | 字符串 | 拼接列表 |
| `str(value)` | 任意 | 字符串 | 转文本 |
| `len(text)` | 字符串 | 整数 | 长度 |

### 形状生成器

形状生成器返回**层列表**，每一层是一个字符串，层内的行用换行分隔——和 `layers:` 的写法
完全一致，所以可以整段替换，也可以和手写层混用。

| 函数 | 参数 | 产出 |
| --- | --- | --- |
| `ring(radius, symbol, thickness?, center?)` | 整数 1..16, 字符, 整数 1..8, 字符 | 一层，边长 `2*radius+1` 的方环；`center` 填正中央一格 |
| `plate(width, depth, symbol)` | 整数 1..32 ×2, 字符 | 一层实心板 |
| `box(width, height, depth, symbol, hollow?)` | 整数 1..32 ×3, 字符, 布尔 | 多层外壳（默认空心） |
| `repeat(layer, times)` | 字符串, 整数 1..32 | 同一层重复 n 次 |

```yaml
# 整段替换
    layers: "${box(3, 4, 3, 'C')}"
# 或者拼接：一层生成 + 一层手画
    layers:
      - "${plate(5, 5, 'B')}"
      - |
        BBBBB
        B   B
        B A B
        B   B
        BBBBB
```

生成器有硬上限：**一次生成最多 32768 格**（32×32×32）。超过就直接报错，而不是把编译器
撑死。

## 求值结果看得见

编辑器里把光标放在调用上就能看到结果：

```
    layers:
      - "${ring(4, 'R')}"   → 9x1x9 · 81 格
```

- 停在函数名上：hover 显示签名、参数区间、返回类型；
- 参数区间和默认值来自函数表，不是注释；
- 调用出错时诊断指向参数位置。

## 诊断码

| 码 | 含义 |
| --- | --- |
| `UY113` | 参数里的变量没有定义 |
| `UY140` | 未知函数（会列出可用函数并猜你想写的） |
| `UY141` | 参数个数/类型/区间不对，或函数内部拒绝（例如图案过大） |
| `UY142` | 参数是运行期变量，或者把返回列表的函数塞进了字符串 |
| `UY144` | 嵌套超过 3 层 |

## 边界（重要）

允许求值不等于允许编程。以下都**不支持**，而且短期内不会支持：

- **用户定义函数**：递归的终止不可判定，输出大小不可预知，编辑器无法预览，补丁和快照也
  无从下手——那正是"数据变成程序"的临界点；
- **条件与循环**：`if` / `for` 一律没有。需要逻辑就用 `on:` 的运行期条件；
- **算术表达式**：`2 * tier + 1` 暂时不行，参数只能是字面量或变量；
- **读游戏状态**：函数看不到方块、注册表、标签内容、时间、随机数；
- **副作用**：函数不能注册、不能改文件、不能发事件。

一句话：函数是**纯的、全的、静态可知的、有界的**。这四点是"编译器永远知道脚本产出什么"
的前提，也是 `docs/loaders.md` 里"同一脚本在三加载器产出字节一致"的前提。

## 动作函数：数据包里的命令

纯函数算值，**动作函数做事**。动作函数就是数据包自己的 `.mcfunction`，声明在 `datapack:` 下：

```yaml
datapack:
  data/uniyaml/function/ritual_start.mcfunction:
    - "effect give @a[distance=..10] minecraft:regeneration 10 1"
    - "particle minecraft:end_rod ~ ~1 ~ 2 2 2 0 40"
    - "say 仪式开始了"
```

> 一条命令一行；也可以写成块字符串（`|`），注释用 `#`。

事件里用 `run_function` 调用：

```yaml
on:
  - event: block.right_clicked
    when: ["block.id == \"minecraft:beacon\""]
    do:
      - run_function: uniyaml:ritual_start     # 自己的函数
      - run_function: minecraft:some_function  # 任何数据包里的函数
```

### 拿回返回值：`store`

命令和函数都返回一个**整数结果**（Brigadier 的 result）。用 `store` 把它写进变量，后面的动作和
条件就能读 `vars.<名字>`：

```yaml
    do:
      - run_function: {id: uniyaml:ritual_start}
      - run_command:
          command: "execute if entity @a[distance=..10]"
          store: nearby_players
      - message: "&e附近玩家: ${vars.nearby_players}"
```

- `store: name` 写全局变量，条件里读 `vars.name`；
- `store: pvar.name` 写玩家变量，条件里读 `pvar.name`；
- 只有**整数**：字符串和对象拿不到（这是命令接口的上限）。

### 加载期校验

每一行命令在 `/reload` 时用游戏自己的命令表（Brigadier dispatcher）解析一遍，写错会得到：

```
warning[UY160]: 函数里的命令无法解析：data/uniyaml/function/ritual_start.mcfunction 第 2 行 `particle ...`
```

这样"命令行写错"从运行时静默失败变成编辑/重载时可见。

### 边界

| 项 | 说明 |
| --- | --- |
| 不透明 | 命令体对我们是不透明字符串；静态检查只到"根命令存在、参数能解析" |
| 不分析递归 | 和原版一致，`maxCommandChainLength` 兜底 |
| 只在运行期 | 动作函数不参与编译期求值，不会破坏字节一致性与预编译对账 |
| 权限 | 以服务端权限（level 2）运行；不要把玩家输入拼进命令 |
| 性能 | 每个命令都是一次 dispatcher 调用，`level.tick` 里调重函数会掉 TPS |

## 与 `generate:` 的关系

`generate:` 是**数据展开**（按标签内容枚举），函数是**值计算**（按参数算一个值）。两者
目的不同：

```yaml
generate:
  - for_each: {tag: c:ingots}
    recipes:
      "uniyaml:${item}_smelting":    # 循环变量，generate 处理
        type: minecraft:smelting
        ingredient: "${item}"
```

`generate:` 里的 `${item}` 属于生成器，不是函数参数——在 `generate:` 内部暂时不要写函数
调用。
