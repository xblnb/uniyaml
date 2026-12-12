# 修改已有物品：items_patch

整合包作者最常做的三件事里，"改已有内容"排在第一位（另外两件是加配方、加内容）。KubeJS 用
`ItemEvents.modification` 做这件事；UniYAML 用 `items_patch:`，只改**数据组件**能表达的部分。

```yaml
items_patch:
  minecraft:iron_sword:
    max_damage: 800
    rarity: epic
  "#c:tools/swords":
    max_stack_size: 1
  minecraft:golden_apple:
    food:
      nutrition: 8
      saturation: 1.2
      always_edible: true
```

## 语义

- 键是**物品 id**，或 `#标签`（对标签里每个成员生效）；
- 后写的覆盖先写的，所以可以先按标签批量改，再单独修一个物品；
- 只在 **NeoForge** 上生效（走 `ModifyDefaultComponentsEvent`，不需要 mixin）；Fabric/Forge 上会跳过并在日志里说明；
- 补丁在启动期应用一次，`/reload` 不会重读——改完要重启游戏。

## 支持的字段

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `max_stack_size` | 整数 1..99 | 最大堆叠 |
| `max_damage` | 整数 1..1000000 | 耐久（设了就默认不可堆叠） |
| `rarity` | `common` / `uncommon` / `rare` / `epic` | 名称颜色 |
| `fire_resistant` | 布尔 | 抗火 |
| `glint` | 布尔 | 强制附魔光效 |
| `food` | 映射 | 见下 |

`food` 的字段：`nutrition`（0..20，默认 4）、`saturation`（0..20，默认 0.6）、
`always_edible`（像金苹果）、`fast_to_eat`（像干海带）。

## 为什么没有 hardness / 工具等级

方块硬度、工具挖掘速度这些**不是数据组件**，是代码里的属性。KubeJS 改它们靠 mixin 进
`Item`/`Block` 的构造；我们不引 mixin，所以这些字段**故意没有**——写一个改不动的字段比不提供
更糟。需要改这些的整合包，继续走 KubeJS 或一个专用 mod。

## 诊断

| 码 | 含义 |
| --- | --- |
| `UY150` | 键不是合法的物品 id / 标签 |
| `UY151` | 数值越界、`rarity` 非法，或整条补丁什么都没写（警告） |
| `UY002` | 字段名拼错（会给出可用字段和"你是不是想写"提示） |
| `UY004` | 字段类型不对 |

## 方块补丁（Fabric / NeoForge / Forge）

方块的“硬度、光照、声音”**不是数据组件**，是构造方块时写进代码的属性，没有数据侧事件。
Fabric 上我们用 BlockStateBaseMixin 在读取这些 getter 时拦截，效果等价于改属性，但不重新注册方块：

```yaml
blocks_patch:
  minecraft:stone:
    hardness: 1.5
    light: 3
  minecraft:glass:
    sound: glass
```

| 诊断 | 含义 |
| --- | --- |
| UY170 | 键不是合法的方块 id |
| UY171 | 整条补丁没有任何字段（警告） |
| UY172 | 字段名/数值非法（light 必须是 0..15） |
| UY173 | 当前加载器不支持 locks_patch（NeoForge/Forge，警告） |

改掉落和标签仍然走数据：

```yaml
loot:
  minecraft:stone:
    pools:
      - rolls: 2
        entries: [{item: minecraft:gravel}]

tags:
  block:
    minecraft:stone:
      add: [minecraft:needs_iron_tool]
```

**指令预算**：从 20 抬到 22。items_patch 是第 20 条，locks_patch 是第 21 条，最后一条留给
entity_attributes（见 [dsl-boundaries.md](dsl-boundaries.md)）。
## 实体属性（NeoForge / Forge）

```yaml
entity_attributes:
  minecraft:zombie:
    max_health: 40
    movement_speed: 0.3
```

走加载器的 EntityAttributeModificationEvent（它的 dd 会覆盖已有数值），所以能调高也能调低。
Fabric 没有对应事件，写 entity_attributes 会得到 UY177 并忽略。诊断：UY174 非法实体 id、
UY175 未知属性、UY176 空补丁（警告）。

## 验证

```powershell
.\tools\lint.ps1 --items-patch-check    # 解析、标签、food、错误码，9 条断言
```

启动日志会打印实际生效的值，方便确认"我的补丁到底有没有落地"：

```
UniYAML: items_patch minecraft:iron_sword -> stack=1 damage=800 rarity=EPIC
```

## 拿手上的物品生成补丁

游戏里对着手里的物品执行：

```
/uniyaml hand
```

它会输出一段可以直接粘贴的 `items_patch`（当前的堆叠/耐久/稀有度，外加该物品的标签列表）。
这对应 KubeJS 的 `/kjs hand`。
