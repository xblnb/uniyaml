# 预编译：不启客户端，让游戏把结论指回你的源码行

编辑器检查的是"我们定义的规则"，游戏拒绝内容时用的是**它自己的加载器**。
两者不一致时只有一个办法能确定：让真实 JVM 加载一遍。

**预编译**就是这件事的最小形态——无客户端、无窗口、不加载资源包贴图，
加载完自动退出，结论**只保留能指到我们脚本内容的那些**，并映射回 `文件:行:列`：

```
error[UY120]: 游戏没有加载 recipe `uniyaml:zz_bad`  --> zz-verify.yaml:3:3
  = 游戏原话: [RecipeManager/]: Parsing error loading recipe uniyaml:zz_bad
error[UY121]: 游戏报告了我们的内容 `uniyaml:modify/minecraft_blocks_iron_ore_3`
  --> community-03-loot.yaml:135:9
  = 游戏原话: Couldn't parse element ... Unknown registry key ... minecraft:copper_nugget
```

其它模组的日志不进结论——要看完整日志就自己开 `logs/latest.log`，我们不干预。

## 怎么跑

```powershell
.\gradlew.bat runServer -Pprecompile      # 开发侧（真 JVM + 全部模组，无客户端）
.\tools\precompile.ps1 -Instance <实例>    # 玩家/整合包侧：只装配实例，不重实现加载
.\tools\precompile.ps1 -Instance <实例> -DryRun   # 只打印会怎么启动
```

产物与退出码：

| 文件/行为 | 内容 |
| --- | --- |
| `config/uniyaml/last-run.diag` | `error[UY120/UY121]` + `--> 文件:行:列` |
| `config/uniyaml/last-run.json` | 机器可读：`ok / expected / problems / logHits / entries[{kind,id,file,line,message}]` |
| 退出码 | `0` = 游戏全接受；`2` = 有内容被丢弃或有指向我们的错误 |
| 控制台 | 只打映射后的结论（不是整份游戏日志） |

## 判据

| 判据 | 怎么来 |
| --- | --- |
| 差集 | 期望 = `ScriptData` 里我们生成的 `data/...` 路径 → id；实际 = `RecipeManager.getRecipes()` / `ServerAdvancementManager.getAllAdvancements()` / `ReloadableServerRegistries.getKeys(LOOT_TABLE)` / `BuiltInRegistries.*.getTagNames()` |
| 日志 | 只留同时满足：提到我们生成过的 id 或 `uniyaml_scripts`、级别 WARN/ERROR、不是我们自己的 logger |

映射：先按资源来源文件找 id 出现的行；来源未知（聚合产物）时在脚本根目录里搜。
找不到就退回该文件第 1 行——宁可指到文件，也不假装精确。

## 实测（63 模组，`runs/server`）

| 场景 | 结果 |
| --- | --- |
| 注入一条未知物品的配方 | `UY120 uniyaml:zz_bad --> zz-verify.yaml:3:3`，退出码 2 |
| 修掉后 | `expected=190 problems=0 logHits=0`，退出码 0 |
| 开发期抓到的真问题 | `create:pressing` 不允许 `processing_time`、`loot.modify` 子表用了不存在的 `minecraft:generic`、配方补丁 `to` 指向不存在的物品 |

## 边界

- 资源包侧（模型/语言/贴图缺失）不在判据里：它们不会让数据包加载失败；
- 世界生成只有重启后才进注册表，预编译只比对已加载部分；
- `precompile.ps1` 依赖实例里已安装的 NeoForge 版本配置与 `libraries/`。
