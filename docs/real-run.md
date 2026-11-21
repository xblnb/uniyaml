# 真实运行验收：不启客户端，拿游戏的真实结论

编辑器里的检查用的是"我们自己定义的规则"，游戏拒绝一份内容时用的是**它自己的加载器**。
两者不一致时只有一个办法能确定：让真实的 JVM 把内容加载一遍。

`run-real` 就是这件事的最小形态：**没有客户端、没有窗口、不加载资源包贴图**，
加载完自动退出，结论只有两条——

1. 游戏自己的日志里，与我们相关/属于错误的行（**原文**，不转述）；
2. 「我们生成的 id」与「游戏内存里真实存在的 id」的差集。

## 一、怎么跑

### 开发侧（已经有 63 模组实例）

```powershell
.\gradlew.bat runServer -Pvalidate
```

会在启动完成后**强制做一次资源重载**（保证游戏真的读了一遍我们生成的包），然后：

```
UniYAML: 真实运行验收模式（无客户端），加载完成后自动退出
UniYAML: === 游戏日志（原文，与我们相关 / 错误行）===
UniYAML: | [..] [Worker-Main-9/ERROR] [LootDataType]: Couldn't parse element ...
UniYAML: === 期望 vs 实际 ===
UniYAML: 游戏没有加载 loot_table uniyaml:modify/minecraft_blocks_iron_ore_3（来自 ...）
UniYAML: 期望 190 条，游戏缺少 1 条，日志里 265 行可疑（共 2604 行）
UniYAML: 验收失败，退出码 2
```

产物：`config/uniyaml/last-run.json`（差集）、`config/uniyaml/last-run.log`（游戏日志原文摘录）。
退出码：`0` 全接受、`2` 有内容被游戏丢弃。

### 玩家/整合包作者侧（`tools/run-real.ps1`）

```powershell
.\tools\run-real.ps1 -Instance "D:\instances\my-pack" -DryRun   # 只看会怎么启动
.\tools\run-real.ps1 -Instance "D:\instances\my-pack"           # 真跑
```

它只做装配，不重新实现加载：

1. 读实例里**玩家已经装好的** `versions/neoforge-*/neoforge-*.json`；
2. 按 `libraries[]` 拼 classpath（用 `@argfile` 绕开 Windows 命令行长度限制）；
3. 把 launch target 从 `forgeclient` 翻成 `forgeserver`，加 `--nogui --gameDir`；
4. 加"轻"开关：`-Xmx2048m`、`-XX:+UseSerialGC`、`-XX:TieredStopAtLevel=1`、`-Xshare:auto`、
   `-Dfml.queryResult=confirm`、`-Duniyaml.validate=true`；
5. `java @uniyaml-run.args` **直接继承控制台 stdio**——游戏的日志就出现在你的终端里，
   同时完整日志仍在 `<实例>/logs/latest.log`。

## 二、为什么不把 codec 当结论

codec 只回答"这段 JSON 形状对不对"。真实加载才会暴露：

| 现象 | 例子（本仓库实测） |
| --- | --- |
| 字段语义被拒绝 | `create:pressing` 带 `processing_time` → `Recipe specified a duration. Durations have no impact on this type of recipe.` |
| 物品 id 不存在 | 掉落写 `minecraft:copper_nugget` → `Unknown registry key in ResourceKey[minecraft:item]: minecraft:copper_nugget` |
| 参数集不存在 | 战利品子表 `type: minecraft:generic`（1.21 已无此 param set）→ 整张表加载失败 |
| 加载期改写/条件 | `neoforge:conditions`、模组自己的 load 钩子 |

前两条在静态检查里**一个字都不会说**（甚至因为契约被判"不可靠"而被静默降级），
只有真机把它们抓出来。

## 三、判据为什么可信

不用解析日志文本（日志措辞会变、还可能被截断），而是做集合对照：

```
期望 = ScriptData 里我们生成的 data/... 路径 → 注册表 id
实际 = RecipeManager.getRecipes() / ServerAdvancementManager.getAllAdvancements()
       / ReloadableServerRegistries.getKeys(LOOT_TABLE) / BuiltInRegistries.*.getTagNames()
```

差集里的每一条都是"我们写了、游戏没有"。这是可自证的：如果游戏没加载，它就必然出现在差集里。
日志原文是**证据**（告诉你为什么），差集是**判据**（告诉你有没有）。

## 四、已知边界

- 资源包侧（模型/语言/贴图缺失）不在判据里：那些不会让数据包加载失败；
- 需要"世界生成"的内容只有重启后才会进注册表，验收只比对已加载的部分；
- `run-real.ps1` 依赖实例里已安装的 NeoForge 版本配置（官方启动器/Prism/MultiMC 都会生成）；
  实例没有 `libraries/` 时先让启动器跑一次把库下全。
