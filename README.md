# UniYAML

面向 Minecraft **1.21.1 / NeoForge** 的数据驱动脚本模组，定位参考 KubeJS：用 YAML 描述配方、物品、方块、事件与其它注册内容，尽量做到「改配置即可，不用写 Java」。

当前状态：**开发环境脚手架**（能编译、能启动客户端/服务端、Mixin 已挂好，尚未实现脚本层）。

## 环境

| 项 | 版本 |
| --- | --- |
| Minecraft | 1.21.1 |
| NeoForge | 21.1.251 |
| Java | 21（`JAVA_HOME` 指向 JDK 21） |
| Gradle | 8.14（wrapper 自动下载） |
| 构建插件 | ModDevGradle 2.0.147 |
| 映射 | 官方 Mojang mappings（1.21 起无需 refmap） |

## 常用命令

```bash
# 编译并打包（产物在 build/libs/uniyaml-<version>.jar）
.\gradlew.bat build

# 启动开发客户端
.\gradlew.bat runClient

# 启动开发服务端
.\gradlew.bat runServer

# 数据生成（输出到 src/generated/resources）
.\gradlew.bat runData

# 清理
.\gradlew.bat clean
```

首次运行会下载 Minecraft / NeoForge 依赖并反编译，几分钟属正常。之后的构建会命中缓存。

## 目录结构

```
src/main/java/com/uniyaml/          Java 源码（主类 UniYaml）
src/main/resources/
  META-INF/neoforge.mods.toml       模组元数据（含 [[mixins]] 声明）
  uniyaml.mixins.json               Mixin 配置
src/generated/resources/            数据生成输出（也打进 jar）
```

## 网络说明（重要）

`maven.neoforged.net` 在本机被 DNS 污染 / SNI 阻断，直连会 20s 超时。因此：

- **插件**：走 Gradle 官方插件门户（`plugins.gradle.org` 上有 `net.neoforged.moddev` 的 marker 和实现 jar）。
- **NeoForge 依赖**：`settings.gradle` 里把 `https://bmclapi2.bangbang93.com/maven`（USTC 承载的 BMCLAPI 镜像）排在 `mavenCentral()` 之前。

如果以后镜像挂了，可以把 `settings.gradle` 里的镜像换成任意可用的 `maven.neoforged.net/releases` 代理；反过来，如果换到能直连的网络，删掉镜像仓库也能正常工作。

## 下一步（脚本层）

1. 选 YAML 解析器（SnakeYAML / Jackson YAML），加进 `dependencies`。
2. 定义脚本目录（`kubejs` 类比：`config/uniyaml/` 或 `uniyaml/`）与重载命令。
3. 事件系统：把 NeoForge 的 `IEventBus` / `NeoForge.EVENT_BUS` 暴露成 YAML 可订阅的名字。
4. 注册层：物品 / 方块 / 配方 / 战利品表等。
5. 热重载与错误报告（YAML 行号、跳过而不是崩溃）。
