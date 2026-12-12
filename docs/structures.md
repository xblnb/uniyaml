# 多方块结构：用 YAML 描述机器与仪式

科技 mod 的机器、魔法 mod 的仪式，本质都是一个**形状 + 一个检测点**：外壳摆对，核心方块
才起作用。这类形状在 Java 里是硬编码的，玩家想改一个格、换一种外壳，就只能改源码或整个
换掉。

UniYAML 把形状变成数据：`structures:` 描述图案，`structures_patch:` 改别人的定义，
`structures_remove:` 让它失效。图案只由方块 id、方块标签和方块状态组成，所以用任何 mod
的方块拼出来都行。

```yaml
structures:
  uniyaml:blast_stack:
    controller: uniyaml:stack_core
    layers:
      - |
        CCC
        CXC
        CCC
      - |
        CGC
        C C
        CGC
    palette:
      C: uniyaml:fire_brick
      X: uniyaml:stack_core
      G: "#c:glass_blocks"
    anchor: [1, 0, 1]
    mirror: true
    rotate: true
```

## 图案怎么写

`layers` 的每一项是**一层**，从下往上写。层内每行是 **z 方向的一行**，每个字符是
**x 方向的一格**，所以一层的行数 = z 方向的深度，一行字符数 = x 方向的宽度。

一层只有一行时可以直接写字符串：

```yaml
layers:
  - "CCC"
  - "C C"
```

这两层都是 3x1 的板，高度是 2、深度是 1。

- 空格和 `.` 都表示**这里必须是空气**；
- `palette` 把字符映射到方块；
- 每层宽度必须一致，每层行数也必须一致（`UY131` 会指出是哪一层哪一行）。

`palette` 的取值有四种：

| 写法 | 含义 |
| --- | --- |
| `uniyaml:fire_brick` | 必须是这个方块 |
| `"#c:glass_blocks"` | 必须属于这个方块标签（必须是带引号的字符串） |
| `air` | 必须是空气（与空格等价，用于强调） |
| `any` | 任意**非空气**方块（形状不关心的填充位） |
| `{block: minecraft:furnace, states: {facing: north}}` | 方块 + 状态子集，状态必须完全一致 |
| `{tag: c:storage_blocks, states: {...}}` | 标签 + 状态子集 |

## 锚点与检测点

`controller` 是**检测用的控制方块**：玩家右键它时按图案检查周围。`anchor` 是控制方块在
图案里的位置（从 0 开始的 `[x, y, z]`），默认是底部中央。

锚点格本身应该就是控制方块；不是的话会给 `UY134` 警告——那说明图案里没有控制方块的位置，
机器摆出来也检测不到。

## 匹配与旋转

检测时控制器是原点，每个格子落在
`控制器坐标 + 旋转/镜像(格子 - 锚点)`。旋转绕锚点进行，所以**控制器永远不动**，外壳可以
转——这正是玩家用扳手转机器时的预期。

- `rotate: true`（默认）：四个朝向都试；
- `mirror: true`（默认）：镜像也试；
- 多个朝向都成立时，按 0° → 90° → 180° → 270° → 镜像的顺序取第一个；
- 不成立时，报告**差在哪几格**（世界坐标 + 期望方块 + 实际方块），而不是只说“不成立”。

## 用生成器写参数化形状

尺寸只是参数时不必手画每一行：形状生成器返回层列表，可以直接替换整个 `layers:`，也可以和
手写层拼在一起。

```yaml
structures:
  uniyaml:rune_circle:
    controller: uniyaml:rune_altar
    layers:
      - "${ring(4, 'R', 1, 'A')}"   # 9x9 方环，正中一格是祭坛
    palette:
      R: "#uniyaml:rune_stones"
    anchor: [4, 0, 4]

  uniyaml:hollow_box:
    controller: uniyaml:core
    layers: "${box(3, 4, 3, 'C')}"  # 3x4x3 的空心外壳
    palette:
      C: uniyaml:casing
```

`ring` / `plate` / `box` / `repeat` 的完整参数、上限和错误码见
[functions.md](functions.md)。生成器只是写法糖：落到结构里的永远是普通图案，所以补丁、
快照、`--emit` 和跨加载器哈希都不受影响。

## 修改与删除

```yaml
structures_patch:
  - id: uniyaml:blast_stack
    palette: {C: uniyaml:steel_casing}   # palette 合并
    rotate: false                        # 覆盖
structures_remove:
  - uniyaml:blast_stack
```

- `structures_patch` 按 `id` 命中：`palette` **合并**，`layers` / `controller` / `anchor` /
  `mirror` / `rotate` **覆盖**。补丁在图案冻结之前应用，所以换掉 `layers` 后宽度检查跑的是
  最终形状。
- `structures_remove` 直接让定义失效；之后再打补丁会报 `UY136`（目标不存在）。
- 顺序固定：先收集定义，再按文件顺序打补丁，再删除，最后冻结。

这一点和 `recipes_patch` 是同一个思想：**补丁是数据，不是脚本**。

## 针对 mod 的边界

- **能改的**：形状本身。用任意 mod 的方块、标签、状态拼出机器的样子，或者把已有定义换壳。
- **能删除的**：只要定义在 YAML（或数据包里声明过）里，`structures_remove` 就生效。
- **不能凭空改的**：mod 把图案硬编码在 Java 里时，UniYAML 看不到它，也就无法 patch/remove。
  这种机器的正确用法是：**用 UniYAML 描述它的形状**（外壳照抄），成形时用命令触发 mod 的
  仪式/机器启动。这是“接线”，不是“改源码”。

## 诊断码

| 码 | 含义 |
| --- | --- |
| `UY130` | 结构 id 不合法，或 `controller` 不是方块 id |
| `UY131` | 层宽/层高不一致（同结构每行同样宽、每层同样行数），或图案为空 |
| `UY132` | 图案里用了 `palette` 没定义的字符 |
| `UY133` | `palette` 里定义了但没用到的字符（警告） |
| `UY134` | `anchor` 越界，或锚点格不是控制方块（后者是警告） |
| `UY135` | `palette` 的键不是单字符，或取值既不是方块 id 也不是标签/air/any/映射 |
| `UY136` | `structures_patch` 指向未定义的结构 |
| `UY137` | `structures_remove` 里的 id 不存在（警告） |

## 当前状态

| 能力 | 状态 |
| --- | --- |
| `structures:` 定义 + 校验 + JSON Schema + 补全 | 已实现 |
| 图案匹配（旋转 / 镜像 / 标签 / 状态） | 已实现，`tools/lint.ps1 --structure-check` 覆盖 24 条断言 |
| `structures_patch` / `structures_remove` | 已实现（目录级应用） |
| 生成器写形状（`ring` / `plate` / `box` / `repeat`） | 已实现，见 [functions.md](functions.md) |
| 控制方块右键检测、`/uniyaml structure test|list` | 下一步 |
| 成形/破坏动作（复用 `on:` 的动作表） | 下一步 |
| 原版结构方块 NBT 互通（导入 .nbt / 导出 .nbt） | 下一步 |

图案匹配与补丁/删除的代码是纯数据实现（`com.uniyaml.core.structure`），同一份匹配逻辑
离线自检和游戏内共用，所以编辑器里判定成形、游戏里判定成形不会出现两套结果。
