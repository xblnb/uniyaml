# 1.21.1 NeoForge：性能与代码安全审计

> 审计对象：**1.21.1 / NeoForge 21.1.251**（发布目标）。
> 其他加载器与 1.20.1 暂缓到发布后，相关代码仍在仓库里，但不在本文结论范围内。
>
> 方法：源码审查 + 离线自检（`tools/lint.ps1`）+ 真机日志
> （`runs/verify-server.log`，63 模组 / 14972 条配方 / 25 个脚本，2026-11-21 21:21）。

## 一、安全与稳定性

| 编号 | 问题 | 严重度 | 状态 |
| --- | --- | --- | --- |
| S1 | **资源 id 允许 `..`，可把文件写到 `--emit`/`--pack` 目标目录之外** | 高 | **已修** |
| S2 | `/uniyaml reload <file>` 接受任意路径（脚本目录外也能读） | 中 | **已修** |
| S3 | 事件绑定表跨线程读写下无同步（重载线程写 / 服务端线程读） | 中 | **已修** |
| S4 | `ScriptData` 批量删除未持锁（`synchronizedMap` 的复合操作） | 中 | **已修** |
| S5 | `datapack:` 路径的 `..` 已拒绝（UY025） | — | 已有，实测确认 |
| S6 | 命令权限：`/uniyaml …` 全部要求 permission level 2 | — | 已有 |
| S7 | SnakeYAML 使用 `SafeConstructor`（无任意类实例化），alias/嵌套上限默认开启 | — | 已有 |
| S8 | `!include` / `extends` 允许绝对路径与 `..` | 低（设计取舍） | 记录，不改 |
| S9 | 脚本包置顶覆盖同名原版资源，`PackSource.DEFAULT`（玩家可在包列表关掉） | 低（设计） | 记录 |

### S1 细节（这是本次最实在的一条）

旧的正则（7 处副本）是 `^[a-z0-9_.-]+:[a-z0-9_./-]+$`，`[a-z0-9_./-]` 含 `.`，
于是 `..` 合法。id 会被直接拼成路径：

```yaml
recipes:
  "uniyaml:../../../../../../escaped_outside":
    type: minecraft:crafting_shapeless
    ingredients: [minecraft:stone]
    result: {item: minecraft:stone, count: 1}
```

修复前实测：`.\tools\lint.ps1 --emit x-lint\escape\out2 <文件>` 写出的文件落在
**`E:\Uniyaml\escaped_outside.json`**（工程根目录，而不是 `out2` 里）。

修复后：

```
error[UY021]: 配方 id `uniyaml:../../../../../../escaped_outside` 不合法
已写出 0 个数据包文件到 ...\x-lint\exploit-out
```

三层拦截：

1. `com.uniyaml.core.ResourceId.PATTERN`：命名空间不能是 `.`/`..`；路径不能含 `..`；
   每一段非空。7 个校验器（配方、战利品、进度、物品/方块、世界生成、配方移除规则、契约）统一用它；
2. `LintMain.writeFiles`：写盘前 `normalize()` + 必须落在目标目录内，越界直接失败（兜底）；
3. `--safety-check`：10 项断言把上述行为锁住（含端到端"越界 id 不产出文件"）。

在游戏里这条路径只存在于虚拟包，不会写盘；风险面是 **CLI/CI**（对第三方脚本导出数据包）。

### S3/S4 细节（并发）

- 重载监听器跑在 Minecraft 的重载线程，事件派发在服务端线程。
  `EventBindings` 原来是裸 `LinkedHashMap`：`/reload` 与玩家登录撞上时，`get()` 里
  `List.copyOf(list)` 可能撞上并发 `add`，得到 CME。
  现在所有读写都 `synchronized`，`get()` 在锁内复制快照后再返回。
- `ScriptData` 用 `Collections.synchronizedMap`，但 `entrySet().removeIf(...)` 是
  复合操作，必须在同一把锁里；已补 `synchronized (files)`。
  `paths()` 原本就已经在锁内快照。

## 二、性能

实测数字（63 模组、14972 条配方、25 个脚本）：

| 指标 | 数值 |
| --- | --- |
| 服务端 `Done` | **1.94 s** |
| 脚本编译 25 个文件 | **18 ms**（0 条编译缓存命中） |
| 配方快照导出 14972 条 | **182 ms**（只编码 `uniyaml:` 配方 + 每类首个样本，共 170 条 JSON） |
| 资源重载（原版流程） | ≈ 2 s（这一步是 Minecraft 自己的开销） |
| 每 tick 增量工作 | 3 个早退检查（见下） |

每 tick 的三个钩子（`NeoForgeEventHooks.onServerTick`）都确认是**常量级**：

| 调用 | 成本 |
| --- | --- |
| `RecipeDump.tick` | `written` 为真后直接返回（一次启动只写一次） |
| `RecipeRemover.onServerTick` | 没有 `recipe_remove` 规则时立即返回；有规则时 `getRecipes().size()` 是 `byName.values()` 视图的 O(1) 操作（已核对 1.21.1 `RecipeManager` 源码），再比一次签名 |
| `VariableStore.flushIfDirty` | 非脏直接返回 |

事件热路径：`level.tick` 事件**定义但未接线**（README 已标注），所以没有每 tick 派发成本；
其它事件按事件发生频率派发，`EventRuntime` 在无绑定时直接返回。

内存：`recipes.json` 快照（14972 条）约 8.6 MB 字符串 + `universe.json` 7 MB 是**启动期一次性**
产物，之后常驻的只有 `ScriptData` 里我们生成的那部分（几百个文件）。

### 仍可优化（不阻塞发布，按投入产出排序）

| 编号 | 项 | 影响 | 建议 |
| --- | --- | --- | --- |
| P1 | `PackIndex.list()` 每次都遍历全表并新建 Map | 虚拟包只有几百个文件，实测无感 | 按目录预建 `Map<prefix, List<path>>`，为将来大包留余量 |
| P2 | 启动期 `registry.json`(2.8 MB) / `universe.json`(7 MB) / `names.en_us.json`(0.6 MB) 每次全量重写 | 一次性、未单独计时 | 学 `RecipeDump` 用「mod 签名 + 配方数」做侧车缓存 |
| P3 | `RecipeFilters.signature()` 每 tick 拼一次小字符串 | 可以忽略 | 规则变更时缓存即可 |
| P4 | `PackIndex.of` 把全部字符串复制成 `byte[]` | 包小时无所谓 | 惰性编码 + 缓存 |

## 三、怎么复跑

```powershell
.\tools\lint.ps1 --safety-check      # 10 项路径安全断言
.\tools\lint.ps1                     # 示例语料（18/21 通过，3 个是故意写坏的演示文件）
.\tools\lint.ps1 --version-check     # 1.20.1 / 1.21.1 语法差异（保留，不阻塞发布）
.\tools\typecheck.ps1                # 对真实 MC/NeoForge 类编译（172 文件）
.\gradlew.bat build --offline
```

真机回归（需要 63 模组实例）：`runs\server` 下启动一次服务端，确认
`UY038`/`UY048` 为 0、`Done` 在 2 s 量级、`UniYAML: 生效 25 个脚本文件` 一行出现。

## 四、本次改动清单

- 新增 `core/ResourceId`（id 校验单一事实来源）+ `--safety-check`
- 7 处 id 正则改为 `ResourceId.PATTERN`：配方、战利品、进度、物品/方块、世界生成、
  配方移除规则、契约
- `LintMain.writeFiles` 增加目录逃逸兜底
- `ScriptManager` 单文件重载限制在脚本目录内（`UY011`）
- `EventBindings` 全部读写加锁；`ScriptData` 批量删除持锁
