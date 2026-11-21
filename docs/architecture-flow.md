# 底层是怎么跑的（流程图 + 每一步的证据）

本文只讲**运行时**：从游戏启动到脚本内容生效，再到预编译把结论映射回源码。
编译期（`LintMain` 校验/导出）见 README 与 [versions.md](versions.md)。

## 一、总览

```mermaid
flowchart TD
    subgraph BOOT["1. 启动期（只能做一次）"]
        A1["@Mod / onInitialize"] --> A2["CommonHooks.detectTargetVersion()<br/>McVersion.current"]
        A2 --> A3["ContentBootstrap.load(scripts)<br/>只取 items / blocks"]
        A3 --> A4["DeferredRegister<br/>物品·方块注册"]
        A3 --> A5["StartupContent.set()<br/>worldgen id 留给后面校验"]
    end

    subgraph PACK["2. 虚拟数据包（内容怎么进游戏）"]
        B1["ScriptData<br/>path → JSON"] --> B2["ScriptPackResources<br/>PackResources 薄壳"]
        B2 --> B3["PackIndex<br/>路径解析 + list 语义"]
        B3 --> B4["AddPackFindersEvent<br/>required=true, Position.TOP"]
    end

    subgraph RELOAD["3. 资源重载（脚本 ←→ 原版监听器）"]
        C1["/reload 或 AddReloadListenerEvent"] --> C2["ScriptReloadListener.apply"]
        C2 --> C3["ScriptResolver<br/>!include / extends / vars"]
        C3 --> C4["ScriptCompiler<br/>指令校验 · 文件级隔离"]
        C4 --> C5["DatapackEmitter<br/>配方/战利品/进度/标签/世界生成"]
        C5 --> C6{"内容哈希变了？"}
        C6 -- 是 --> C7["再触发一次 reloadResources<br/>让排在后面的原版监听器读到新内容"]
        C6 -- 否 --> C8["不重复重载"]
    end

    subgraph TICK["4. 每 tick（常量级）"]
        D1["RecipeDump.tick<br/>首次写快照"]
        D2["RecipeRemover.onServerTick<br/>配方数+签名变了才动手"]
        D3["VariableStore.flushIfDirty<br/>脏了才落盘"]
    end

    subgraph RUN["5. 运行期"]
        E1["EventRuntime.dispatch<br/>真实事件 → 条件 → 动作"]
        E1 --> E2["Templates.render<br/>${player.x} / ${vars.x}"]
        E1 --> E3["Actions<br/>message / give / effect / run_command"]
    end

    subgraph PRE["6. 预编译（无客户端，跑完就退）"]
        F1["runServer -Pprecompile"] --> F2["强制 reloadResources 并等待完成"]
        F2 --> F3["期望集合：ScriptData 的 data/... 路径 → id"]
        F2 --> F4["实际集合：RecipeManager / AdvancementManager<br/>/ ReloadableServerRegistries.getKeys / 标签注册表"]
        F3 --> F5["差集 = 游戏没接受的内容"]
        F4 --> F5
        F2 --> F6["日志只留：指向我们的 id / uniyaml_scripts 的 WARN·ERROR"]
        F5 --> F7["映射回 YAML 文件:行:列（UY120/UY121）"]
        F6 --> F7
        F7 --> F8["last-run.diag / last-run.json<br/>退出码 0 或 2"]
    end

    A1 -.->|"构造期"| B4
    B4 -.->|"启动首轮 reload 读到的是构造函数时就有的内容"| C1
    C7 --> C1
    C2 --> D1
```

## 二、关键设计点（每一步为什么这样）

| 步骤 | 为什么这样做 | 证据/代码 |
| --- | --- | --- |
| 启动期只取 `items`/`blocks` | 注册只能在模组构造期发生；配方/标签在数据期 | `ContentBootstrap`、`NeoForgePlatform.init` |
| 内容放虚拟包而不是写盘 | `/reload` 只认数据包；写盘要重启 | `ScriptPackResources` + `AddPackFindersEvent` |
| 包 `required=true` + `TOP` | 必须始终启用，且优先于同名原版/模组资源（配方覆盖靠它） | `ScriptPackFinder` |
| 索引按 `ScriptData.version()` 惰性重建 | 包在脚本跑之前就被构造，构造时快照会一直空 | `ScriptPackResources.index()` |
| 追加一次重载 | NeoForge 把 mod 监听器排在原版之后：第一次读不到我们新生成的配方 | `ScriptReloadListener` 的 `FOLLOW_UP` |
| 每 tick 只做常量级检查 | 15k 配方场景下不能每 tick 全表扫描 | `RecipeDump.tick` / `RecipeRemover` / `VariableStore` |
| 预编译等 `reloadResources` 完成 | 否则比对的是"脚本加载前"的世界，必然全缺 | `CommonHooks.precompileIfRequested` |
| 判据用集合差集而不是日志文本 | 原版对坏配方常常只警告并静默丢弃，日志会漏 | `RealRunReport.build` |
| 日志只留 WARN/ERROR 且含我们的 id | 用户不需要我们转述别人的日志 | `RealRunReport` 过滤 |

## 三、一次改写从 YAML 到游戏的完整路径

```
config/uniyaml/scripts/*.yaml
  └─ ScriptResolver        !include / extends / vars / ${}
      └─ ScriptCompiler    指令校验（UY001..UY116），单文件出错整份不生效
          └─ 各指令编译器   配方 / 战利品 / 进度 / 标签 / 世界生成 / 事件
              └─ ScriptData            path → JSON（内存）
                  ├─ ScriptPackResources → 游戏数据包（data/ 与 assets/ 分开暴露）
                  ├─ 资源重载            原版 Loader 真实解析（配方管理器、战利品注册表…）
                  └─ 预编译              期望 vs 实际 + 日志 → last-run.diag（映射回上面的行号）
```

## 四、预编译的判据

| 层 | 谁判定 | 能发现 |
| --- | --- | --- |
| 编辑器/CLI | 我们的指令规则 | 语法、字段、类型、模板、include、引用（有快照时） |
| codec（已移除，仅历史） | Minecraft 的 codec | JSON 形状/类型；看不到标签、撞 id、加载器条件 |
| **预编译（真机）** | 游戏自己的 loader | 上面全部 + 字段语义、未知物品、param set、模组加载期改写 |

预编译不是"更快的 lint"，它是**唯一能给出"游戏真的接受了没有"的判据**的那一层。
