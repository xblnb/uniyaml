# UniYAML

面向 Minecraft **1.21.1 / NeoForge** 的数据驱动脚本模组，定位参考 KubeJS：用 YAML 描述配方、物品、方块、事件等，改脚本 + `/uniyaml reload` 生效。

## 当前进度

| 部分 | 状态 |
| --- | --- |
| 项目骨架、Gradle 配置、Mixin 声明 | ✅ |
| 编译器核心（位置信息 / 校验 / 错误码 / Schema 生成） | ✅ **已用 javac 实测** |
| 离线 lint CLI | ✅ **已实测，见下方输出** |
| 增量编译 / 单文件重载 / 耗时回显 | ✅ **已实测（CLI 自检）** |
| MC 侧接入（ScriptManager / 命令 / 事件） | ✅ 代码完成，已用 API 桩做类型校验 |
| `./gradlew build` 完整构建 | ⚠️ 仍缺 `neoform-runtime` jar，见「网络说明」 |

## 已实现的东西（这一轮）

### 1. 精确到行列的报错

编译链路全程携带 span：`compose()` → 带位置的节点树 → 校验 → 指令。示例（真实输出，`tools/lint.ps1`）：

```
error[UY001]: 未知指令 `lgo`
  --> examples\scripts\broken.yaml:2:1
   |
 2 | lgo:
   | ^^^
  = 提示: 你是不是想写 `log`？
          可用指令: log, debug

error[UY003]: 指令 `debug` 缺少必填字段 `name`
  --> examples\scripts\broken.yaml:5:1
   |
 5 | debug:
   | ^^^^^
  = 提示: 必填字段: name

error[UY004]: 字段 `name` 期望字符串，实际是整数 123
  --> examples\scripts\types.yaml:3:9
   |
 3 |   name: 123
   |         ^^^
  = 提示: 没加引号的值会被 YAML 解析成数字/布尔；要当字符串用就加引号，例如 "123"
```

错误码：`UY001` 未知指令、`UY002` 未知字段、`UY003` 缺必填、`UY004` 类型不符、`UY005` 语法错误、`UY006` 枚举非法、`UY007` 根节点非映射、`UY008` 重复键、`UY009` IO、`UY010` 执行失败。

**文件级隔离**：一个文件有错，整份不生效；其余文件照常执行。

### 2. 单一事实来源的指令定义

`Directive` 一份定义，同时驱动：校验器、JSON Schema、错误提示里的"可用字段"、`/uniyaml status`。加指令只改一处，不会出现"补全提示和实际校验对不上"。

### 3. 离线 lint（不启动游戏）

```powershell
.\tools\lint.ps1                    # 校验 examples\scripts
.\tools\lint.ps1 <路径> [<路径>...]  # 校验指定文件/目录
.\tools\lint.ps1 --schema           # 打印 JSON Schema
```

内部只依赖 `javac` + SnakeYAML，单文件校验在毫秒级，可直接接到编辑器保存钩子或 CI。

### 4. Schema 补全

启动时会在 `config/uniyaml/uniyaml.schema.json` 生成 schema，示例脚本头部带：

```yaml
# yaml-language-server: $schema=../uniyaml.schema.json
```

VSCode / IDEA 的 YAML 插件据此补全指令、字段、枚举值，并标红未知键。

### 5. 增量编译 + 单文件重载

`ScriptCache` 按「mtime + 大小」快路径命中，再按内容哈希兜底；`/uniyaml reload <文件>` 只重编译并执行那一个文件。

自检输出（`tools/lint.ps1 --cache`，4 个示例文件）：

```
第 1 轮 冷启动                      命中 0 · 重编译 4 · 总耗时 102ms
第 2 轮 无改动                      命中 4 · 重编译 0 · 总耗时 0ms
第 3 轮 只改 mtime（保存但内容没变）  命中 4 · 重编译 0 · 总耗时 0ms
第 4 轮 真改一个文件的内容            命中 3 · 重编译 1 · 总耗时 1ms
```

第 3 轮是关键：格式化工具/编辑器"保存但没改"不会触发重编译。

### 6. 游戏内命令

```
/uniyaml reload            全量重载，回显「生效数 / 重编译数 / 缓存数 / 编译耗时 / 执行耗时」
/uniyaml reload <文件>     只重载一个文件
/uniyaml status            脚本目录、已生效文件、已注册执行器
/uniyaml errors            上次重载的诊断（错误码 + 位置 + 消息）
/uniyaml docs              指令一览
/uniyaml docs <指令>       字段表（类型、必填、说明）
```

`docs` 直接读 `Directive` 定义，新增指令无需再写文档。

## 环境

| 项 | 版本 |
| --- | --- |
| Minecraft / NeoForge | 1.21.1 / 21.1.251 |
| Java | 21（`JAVA_HOME` = `E:\jdk-21\jdk-21.0.12.1+1`） |
| Gradle | 8.14（wrapper） |
| 构建插件 | ModDevGradle 2.0.147（来自 Gradle 官方插件门户） |
| YAML | SnakeYAML 2.2 |
| 映射 | 官方 Mojang mappings（无需 mixin refmap） |

## 常用命令

```powershell
.\gradlew.bat build        # 编译打包（需先解决网络）
.\gradlew.bat runClient
.\gradlew.bat runServer
.\gradlew.bat runData

.\tools\lint.ps1           # 离线校验脚本（不依赖以上任何一步）
```

## 目录结构

```
src/main/java/com/uniyaml/
  core/                     纯 Java，不依赖 Minecraft
    SourceSpan/SourceFile   位置与源码
    YamlReader              compose() + 保留行列 + 重复键检测
    Diagnostic              错误码 / 渲染 caret 片段
    Directive/FieldSpec     指令契约（单一事实来源）
    DirectiveRegistry       内置指令表
    ScriptCompiler          校验 → Instruction 列表
    ScriptCache             增量编译（mtime+大小 → 哈希兜底）
    SchemaGenerator         指令表 → JSON Schema
  cli/LintMain              离线 lint + 增量自检入口
  script/                   Minecraft 侧
    ScriptManager           扫描 / 编译 / 分发 / 错误汇总 / 生成 schema
    ScriptHandler           执行器接口
    handlers/               log、debug
  command/UniYamlCommand    /uniyaml reload|status
  event/UniYamlEvents       服务端启动加载 + 命令注册
examples/scripts/           示例脚本（含故意写错的，给 lint 演示用）
tools/lint.ps1              离线校验脚本
```

## 脚本格式

```yaml
log:
  - "UniYAML 已加载"
  - "第二条"

debug:
  name: "启动检查"
  level: warn      # info / warn / error
```

根节点是映射，**键 = 指令**。游戏内 `/uniyaml reload` 重载，`/uniyaml status` 查看目录、已生效文件、已定义指令。

## 网络说明

`maven.neoforged.net` 的 DNS 被污染、TLS 被重置。当前处理：

1. 插件走 Gradle 官方门户（`net.neoforged.moddev` 的 marker 与实现 jar 都在 `plugins.gradle.org`）；
2. NeoForge 依赖走 `https://bmclapi2.bangbang93.com/maven`（USTC 承载）；
3. 仍缺 `net.neoforged:neoform-runtime:2.0.31`（镜像不收录）。解决办法：
   - 开代理后：`.\gradlew.bat build -Dhttps.proxyHost=127.0.0.1 -Dhttps.proxyPort=<端口> ...`
   - 或在能上网的机器下载该 jar，放进 `%USERPROFILE%\.m2\repository\net\neoforged\neoform-runtime\2.0.31\`，并在 `settings.gradle` 的 `dependencyResolutionManagement.repositories` 里加 `mavenLocal()`。

## 下一步

1. 网络恢复后跑通 `build` / `runClient`，验证 Mixin、命令、热重载；
2. 文件监听（保存即生效）+ `AddReloadListenerEvent` 让 `/reload` 也能重载脚本；
3. 指令扩展：`recipe` / `item` / `block`（接虚拟数据包）；
4. 契约挖掘器（静态扫描 + 运行时采集），把 mod 的数据契约并入 schema。
