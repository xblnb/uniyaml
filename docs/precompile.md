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

## 编辑器里点一下（推荐给玩家）

不需要命令行：VS Code 命令面板执行 **UniYAML: Precompile**（`Ctrl+Alt+P`）。

它会用**你自己实例里的** NeoForge 配置启动一个无窗口服务端（不渲染、不读资源包），
然后把游戏真正拒绝的内容写进 **Problems 面板**，位置指向对应的 YAML 行：

- 运行中用通知显示进度，可随时取消（Ctrl+C 等价）；
- 原始游戏日志在输出面板 **UniYAML Precompile**；
- 世界放在 `<实例>/.uniyaml-precompile`，跑完删除；`eula.txt` 只在缺失时临时创建；
- 退出码 0 且无差异 → "预编译通过"；否则提示问题数并可直接跳到 Problems。

它和下面两种方式跑的是同一个流程、同一份 `last-run.json`：

| 入口 | 谁用 | 前提 |
| --- | --- | --- |
| VS Code 命令 `UniYAML: Precompile` | 玩家 / 整合包作者 | 已安装扩展 + 实例里装过 NeoForge |
| `tools/precompile.ps1 -Instance <实例>` | 有仓库的开发者 | 仓库 + PowerShell |
| `gradlew runServer -Pprecompile` | 贡献者 / CI | 仓库 + Gradle 构建 |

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

## 性能 / OOM / 存档污染

预编译的本质是**启动一个无头服务端**，所以按服务端的标准对待它。

### 性能（63 模组，实测）

| 阶段 | 实测 |
| --- | --- |
| JVM + 模组加载 → `Done (6.6s)` | 6.6 s |
| 强制数据重载 + 比对 + 写报告 | 4.0 s（`precompile total 4002 ms`） |
| 整个进程（含 Gradle/启动器开销） | 44 s 内结束 |

- 无客户端、无资源包、无窗口：`--nogui` + server launch target；
- `-XX:+UseSerialGC -XX:TieredStopAtLevel=1 -Xshare:auto`：单次短命进程不追求吞吐，起得更快、内存更省；
- **不 `saveAllChunks`**：直接退出，省掉收尾的世界写盘（旧实现 `halt(false)` 会存盘）。

### OOM

| 措施 | 作用 |
| --- | --- |
| `-Xmx`：`-MaxHeapMb` 指定；默认按空闲物理内存取 2–8 GB（free/3） | 60+ 模组需要余量，但不会吃满机器 |
| `-XX:+ExitOnOutOfMemoryError` | OOM 立刻带码退出，不在 swap 里抖几分钟 |
| `-XX:MaxMetaspaceSize=1g` | 模组元空间失控时快速失败 |
| 退出路径：flush 后 `Runtime.halt(code)` | `System.exit` 会跑 NeoForge/ModLauncher 的 shutdown hook，**实测会挂住、进程不退**（日志已打"退出码 0"但 JVM 还活着）；halt 不跑 hook，也不存盘 |

### 存档污染

| 措施 | 说明 |
| --- | --- |
| `--universe <实例>/.uniyaml-precompile --world precompile` | 世界写进可丢弃目录，不碰 `saves/` 或开发用的 `runs/server/world` |
| 从该目录作为 cwd 启动 | 让它读我们写的 `server.properties`（flat、无结构、`sync-chunk-writes=false`） |
| 跑完删除该目录 | `-KeepWorld` 可保留排查；Gradle 路径留在 `runs/server/` 下（已 gitignore） |
| `eula.txt` | 只在缺失时创建，跑完删除我们创建的那份 |

实测：一次预编译前后，`runs/server/world` 的 mtime 停在更早的运行（23:15:15），本次（23:53）没有写过它。

## 边界


- 资源包侧（模型/语言/贴图缺失）不在判据里：它们不会让数据包加载失败；
- 世界生成只有重启后才进注册表，预编译只比对已加载部分；
- `precompile.ps1` 依赖实例里已安装的 NeoForge 版本配置与 `libraries/`。
