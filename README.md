# UniYAML

面向 Minecraft **1.21.1 / NeoForge** 的数据驱动脚本模组，定位参考 KubeJS：用 YAML 描述配方、物品、方块、事件与其它注册内容，改脚本 + `/uniyaml reload` 即可生效。

## 当前状态

| 部分 | 状态 |
| --- | --- |
| 项目骨架、Gradle 配置、Mixin 声明 | ✅ 已完成 |
| 脚本层骨架（目录扫描 / YAML 解析 / 指令分发 / 重载命令） | ✅ 代码已写，**尚未编译验证** |
| 完整编译 / 启动游戏 | ⚠️ 被网络卡住，见下节 |

**待解决的一件事**：`./gradlew build` 需要从 `maven.neoforged.net` 下载 `net.neoforged:neoform-runtime:2.0.31`（MDG 的 Minecraft 反编译工具）。这台机器直连该域名会被 TLS 重置，国内镜像也不收录这个包。**只要有一次可用的网络（代理/VPN），这条命令之后就能正常构建**；其余依赖已全部到位。

## 环境

| 项 | 版本 |
| --- | --- |
| Minecraft | 1.21.1 |
| NeoForge | 21.1.251 |
| Java | 21（`JAVA_HOME` = `E:\jdk-21\jdk-21.0.12.1+1`） |
| Gradle | 8.14（wrapper 从腾讯镜像下载） |
| 构建插件 | ModDevGradle 2.0.147（来自 Gradle 官方插件门户） |
| 映射 | 官方 Mojang mappings（1.21 起不再需要 mixin refmap） |
| YAML | SnakeYAML 2.2 |

## 常用命令

```powershell
.\gradlew.bat build        # 编译 + 打包 -> build/libs/uniyaml-0.1.0.jar
.\gradlew.bat runClient    # 开发客户端
.\gradlew.bat runServer    # 开发服务端
.\gradlew.bat runData      # 数据生成 -> src/generated/resources
.\gradlew.bat clean
```

首次成功构建会下载 Minecraft / NeoForge 依赖并反编译，几分钟属正常。

## 网络说明（重要）

本机 `maven.neoforged.net` 的 DNS 被污染（解析到 69.171.247.32，Facebook 的地址段），TLS 握手被重置。处理方式：

1. **插件**走 Gradle 官方门户 —— `net.neoforged.moddev` 的 marker 与实现 jar 都在 `plugins.gradle.org` 上，已可用。
2. **NeoForge / NeoGradle 构件**走 USTC 承载的 BMCLAPI 镜像（`settings.gradle` 中排在 `mavenCentral()` 之前）：
   `https://bmclapi2.bangbang93.com/maven` → 302 到 `https://mirrors.ustc.edu.cn/bmclapi/`。
3. **仍缺** `neoform-runtime`（镜像 404）。两条路：
   - 开代理后执行构建：`.\gradlew.bat build -Dhttps.proxyHost=127.0.0.1 -Dhttps.proxyPort=<端口> -Dhttp.proxyHost=127.0.0.1 -Dhttp.proxyPort=<端口>`
   - 或在能上网的机器上下载 `neoform-runtime-2.0.31.jar`，放到 `%USERPROFILE%\.m2\repository\net\neoforged\neoform-runtime\2.0.31\`，并把 `mavenLocal()` 加进 `settings.gradle` 的 `dependencyResolutionManagement.repositories`。

换到能直连的网络时，把 `settings.gradle` 里的镜像整段删掉即可，构建脚本本身是标准 MDG 写法。

## 目录结构

```
src/main/java/com/uniyaml/
  UniYaml.java                 模组入口
  script/ScriptManager.java    脚本扫描、解析、指令分发（单例）
  script/ScriptHandler.java    指令接口：新增能力 = 实现它并注册
  script/ScriptFile.java       解析后的脚本文件
  script/ScriptError.java      单条错误（逐条收集，不影响其它脚本）
  script/ScriptContext.java    执行上下文（当前 Server 实例）
  script/handlers/LogHandler.java  内置 log 指令
  event/UniYamlEvents.java     命令注册 + 服务端启动时加载
  command/UniYamlCommand.java  /uniyaml reload|status
src/main/resources/
  META-INF/neoforge.mods.toml  模组元数据（含 [[mixins]] 声明）
  uniyaml.mixins.json          Mixin 配置（目前为空壳，已接好加载链路）
src/generated/resources/       数据生成输出（也打进 jar）
```

## 脚本怎么写

脚本目录：`config/uniyaml/scripts`（首次启动会自动创建并生成 `example.yaml`）。
YAML 根节点是映射，**键 = 指令 id**，值 = 该指令的参数。

```yaml
# config/uniyaml/scripts/example.yaml
log:
  - "UniYAML 已加载"
  - "第二条日志"
```

等价写法：`log: "只有一条"`。

加载时逐文件、逐指令执行；某个文件写错只会在日志里报一条错误并跳过，不会拖垮整个加载。

游戏内命令：

```
/uniyaml reload   # 重新扫描并执行全部脚本
/uniyaml status   # 查看脚本目录、已加载文件数、可用指令
```

日志里每条脚本输出形如 `[UniYAML/example.yaml] UniYAML 已加载`，方便定位是哪份文件生效。

## 打包注意

SnakeYAML 不是 Minecraft 自带库，正式发布前需要用 **JarJar** 内嵌进模组 jar（`neoForge` 配置里的 `jarJar` 或 `[[jarjar]]` 声明），否则玩家端会 `NoClassDefFoundError`。开发环境（`runClient`/`runServer`）不受影响。

## 下一步

1. 解决网络 → 跑通 `build` / `runClient`，验证 Mixin 与命令链路。
2. 配方 / 物品 / 方块注册类指令（`recipe`、`item`、`block` 三个 handler）。
3. 事件订阅：把 `NeoForge.EVENT_BUS` 的事件名映射成 YAML 指令（`on: player_join`）。
4. 接 `AddReloadListenerEvent`，让 `/reload` 也能重载脚本，并支持数据包式热重载。
5. 错误报告增强：YAML 行号、路径通配（`**/*.yaml`）、脚本间依赖顺序。
