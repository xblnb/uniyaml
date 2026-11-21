# 多加载器支持（NeoForge / Fabric / Forge）

## 为什么现在做

KubeJS 在 1.21+ 只发布 NeoForge 版本。Fabric 1.21.1 和 Forge 1.21.1 的玩家目前**没有官方 KubeJS 可用**——这是我们在同一时间窗里最确定的差异点。

但"支持三家"不等于"写三份代码"。目标是把加载器相关的部分压到最小，共享逻辑只写一次。

## 分层

```
core/                 纯 Java：编译、校验、数据包生成、契约、表达式。零 Minecraft 依赖
common/               Minecraft 通用：ScriptManager、命令、PackResources、重载监听器
platform/             SPI：Platform 接口 + CommonHooks（三家都调用同一套钩子）
neoforge/  fabric/  forge/    各自入口 + 注册 + 事件接线
```

判断标准：**如果一个类只用到 `net.minecraft.*` 和 Brigadier，它就属于 common**。现在只剩五件事是加载器相关的，全部收口在 `Platform` 接口里。

## 三家差异对照

| 关注点 | NeoForge | Fabric | Forge |
| --- | --- | --- | --- |
| 入口 | `@Mod` 构造器 | `ModInitializer#onInitialize` | `@Mod` 构造器 |
| 配置目录 | `FMLPaths.CONFIGDIR` | `FabricLoader.getInstance().getConfigDir()` | `FMLPaths.CONFIGDIR` |
| 物品/方块注册 | `DeferredRegister.Items/Blocks` | `Registry.register(BuiltInRegistries.ITEM, id, ...)` | `DeferredRegister`（Forge 版） |
| 资源包注入 | `AddPackFindersEvent` | `ResourceManagerHelper.registerBuiltinResourcePack` | `AddPackFindersEvent` |
| 资源重载 | `AddReloadListenerEvent` | `ResourceManagerHelper.registerReloadListener` | `AddReloadListenerEvent` |
| 命令注册 | `RegisterCommandsEvent` | `CommandRegistrationCallback` | `RegisterCommandsEvent` |
| 服务端启动 | `ServerStartedEvent` | `ServerLifecycleEvents.SERVER_STARTED` | `ServerStartedEvent` |
| 当前服务端 | `ServerLifecycleHooks` | `MinecraftServer` 由事件传入 | `ServerLifecycleHooks` |
| 映射 | 官方 Mojang | Yarn 或 official | 官方 Mojang（Forge 1.21.1 用 official） |

关键观察：**命令、PackResources、重载监听器、Brigadier 全部是 Minecraft 通用类**，所以 `CommonHooks` 和 `ScriptPackResources` 一份代码三家复用。

## Fabric 可行性验证结果（2026-11-14，真机）

这台机器上 `maven.neoforged.net` 不可达，但 **Fabric 的三个入口全通**：

| 站点 | 结果 |
| --- | --- |
| `maven.fabricmc.net`（Loom / loader / API / mappings） | ✅ 200 |
| `meta.fabricmc.net`（版本清单） | ✅ 200 |
| Mojang 官方映射与版本文件（Loom 需要） | ✅ 可下载 |

**已跑通的组合**（`fabric/` 子构建，复用主工程 wrapper）：

| 项 | 取值 | 说明 |
| --- | --- | --- |
| Gradle | 8.9（root wrapper） | Loom ≥1.9 要求 8.11+，所以锁 **Loom 1.7.4** |
| Loom | `fabric-loom 1.7.4` | 从 `maven.fabricmc.net` 解析成功 |
| Loader | `0.20.1` | 1.21.1 的最新稳定 |
| Fabric API | `0.116.18+1.21.1` | |
| 映射 | **`loom.officialMojangMappings()`** | 关键决定：共享代码是 mojmap 写的，用 Yarn 等于维护两套名字 |

构建与运行都是真的：

```
> Task :remapJar
> Task :build
BUILD SUCCESSFUL
```

```
[main/INFO] (uniyaml) UniYAML: Fabric 入口启动（共享核心层探针）
[main/INFO] (uniyaml) UniYAML: 共享编译器产出 2 条指令、0 条诊断（跨加载器同一份代码）
[Server thread/INFO] (Minecraft) Done (3.475s)! For help, type "help"
```

**结论**：`com.uniyaml.core`（编译器、校验、配方 schema、契约、事件编译、变量）在两个加载器上是**同一份源码、同一套 mojmap 名字**，不需要 fork。

## Fabric 适配状态（v1 已实现，双版本）

| 能力 | 状态 | 说明 |
| --- | --- | --- |
| 构建（1.21.1） | ✅ | Loom 1.7.4 + Gradle 8.9 + mojmap，loader 0.20.1 / API 0.116.18 |
| 构建（1.20.1） | ✅ | `UNIYAML_MC=1.20.1`，loader 0.16.10 / API 0.92.2 |
| 最终 jar | ✅ | `uniyaml-fabric-1.21.1-0.1.0.jar` / `uniyaml-fabric-1.20.1-0.1.0.jar` |
| 物品/方块注册 | ✅ | `Registry.register` 立即注册，含 food/tool/硬度等属性 |
| 脚本编译 + 数据包 | ✅ | 复用 `com.uniyaml.script` |
| 资源包注入 | ✅ | `MultiPackResourceManagerMixin` 把虚拟包放在最前 |
| 配方生成 | ✅ | 1.21.1 真机 `Loaded 1293 recipes`；1.20.1 真机启动 + 1175 条快照 |
| 热重载 | ✅ | `ResourceManagerHelper` + 追踪重载 |
| 命令 | ✅ | Brigadier 通用，`CommandRegistrationCallback` |
| 事件（进服/离开/死亡/挖掘/右键） | ✅ | Fabric API 回调；1.20.1 没有 `AFTER_DAMAGE`，`entity.hurt` 改用 `ALLOW_DAMAGE` |
| 变量落盘 | ✅ | 复用 `VariableStore` |
| 配方探测 | ⚠️ | Fabric 无 `Recipe.CONDITIONAL_CODEC`，命令返回"不支持" |
| 客户端资源（模型/语言） | ✅ | `CLIENT_RESOURCES` + 预生成；真机无缺失模型告警 |
| 事件取消 | ⚠️ | Fabric 回调大多不可取消，`cancel` 无效 |
| 1.20.1 物品组件 | ⚠️ | 1.20.1 没有数据组件：`lore` / `glint` / `unbreakable` / `attributes` 需自定义 Item 类，暂未实现 |

### 版本差异怎么放

结构性的 API 差异（不是改个常量就行的）放在 `src/compat/v1211` 与 `src/compat/v1201`，
两个目录里是**同名类**，构建时按目标版本选一个：

| 类 | 差异 |
| --- | --- |
| `pack/ScriptPackResources` | 1.20.1 无 `PackLocationInfo`（实现 `packId()`）、`PackMetadataSection` 只有两个参数 |
| `platform/RecipeDump` | 1.20.1 无 `RecipeHolder`、`RecipeSerializer` 无 `codec()`（不写 jsonText 样本） |
| `script/RecipeRemover` | 同上，`RecipeManager.getRecipes()` 直接返回 `Recipe<?>` |
| `platform/ItemFactory` | 1.20.1 无 `DataComponents`，只支持抗火 |
| `platform/BlockFactory` | 压力板/按钮构造器参数不同；`FallingBlock` 无 `codec()` 可覆写 |
| `platform/ToolItems` | 1.20.1 的工具构造器要显式伤害/攻速 |
| `compat/Ids` | `new ResourceLocation` vs `ResourceLocation.parse` |
| `compat/Registries` | `getHolder(id)` vs `getHolder(ResourceKey)` |
| `compat/Effects` | `MobEffectInstance` 收 `Holder` vs 本体 |

加载器 API 差异（Fabric API 版本）同理，放在 `fabric/src/compat/<版本>`。

真机日志（`gradlew -p fabric runServer`，1.21.1）：

```
UniYAML: Fabric 入口初始化
UniYAML: 注册物品 uniyaml:ruby_apple（食物 4/0.3）
UniYAML: 启动期注册 3 个物品、1 个方块
Loaded 1290 recipes
UniYAML: 触发启动后资源重载（13 个数据包文件）
Loaded 1293 recipes
```

## 跨加载器一致性回归

"同一份脚本在两个加载器上产出同一份数据包"是可以用字节证明的，不只靠肉眼。

每次脚本重载会写 `config/uniyaml/manifest.json`：按路径排序的每个资源的 SHA-256 + 整体哈希 +
配方过滤签名。跑完两个加载器后比对这两个文件即可：

```
$ .\tools\regression.ps1
offline manifest hash : 34fd33a151d58f7700b8aa9a545d020f936a9dd89ba15b03ce5f7ea27cf6514b
offline determinism   : OK
cross-loader identity : SKIPPED (the two runs used different script sets)
  neoforge scripts 36D43CF0...
  fabric   scripts DC631DC1...
```

- 第一部分是**离线确定性**：同一批脚本连续两次 `--manifest` 必须同哈希
  （这条曾经红过：`BlockStateTemplates` 的 fence/wall multipart 用 `Map.of`
  建对象，而 `Map.of` 的迭代顺序带 JVM 随机盐，连续两次 `--emit` 字节不同；
  已改成保序的 `JsonObjects.object`）；
- 第二部分需要先各跑一次 dev 服务端（生成运行时清单）；
- 两边脚本集不同时脚本会**明确报 SKIPPED**，而不是拿两组不同输入去比哈希——
  那只会得到"看起来不一致"的假结论。

2026-11-14 实测（同一套脚本）：两边的清单**逐字节相同**（1602 字节，SHA-256 一致），差异为零。

## 适配器草图（Fabric）

```java
public final class UniYamlFabric implements ModInitializer {
    @Override
    public void onInitialize() {
        Platforms.set(new FabricPlatform());
        ((FabricPlatform) Platforms.get()).init();   // 启动期内容注册
    }
}
```

```java
final class FabricPlatform implements Platform {
    @Override public Path configDir() { return FabricLoader.getInstance().getConfigDir(); }
    @Override public MinecraftServer currentServer() { return currentServer; }  // 由 SERVER_STARTED 记录

    @Override
    public void registerContent(List<ItemDef> items, List<BlockDef> blocks) {
        for (ItemDef def : items) {
            Registry.register(BuiltInRegistries.ITEM, id(def), new Item(properties(def)));
        }
        for (BlockDef def : blocks) {
            Block block = Registry.register(BuiltInRegistries.BLOCK, id(def), new Block(blockProperties()));
            Registry.register(BuiltInRegistries.ITEM, id(def), new BlockItem(block, new Item.Properties()));
        }
    }
}
```

注意 Fabric 的注册是**立即注册**，必须塞进 `onInitialize`，不能延后到服务端启动——这一点和 NeoForge 的 `DeferredRegister` 语义不同，但我们的"启动期编译"时机正好吻合。

## 适配器草图（Forge）

Forge 1.21.1 与 NeoForge 的差别主要在包名与依赖：

```java
@Mod(UniYamlCommon.MOD_ID)
public final class UniYamlForge {
    public UniYamlForge() {
        Platforms.set(new ForgePlatform());
        ((ForgePlatform) Platforms.get()).init(FMLJavaModLoadingContext.get().getModEventBus());
    }
}
```

因为 NeoForge 本来就是 Forge 的分叉，`DeferredRegister`、`AddPackFindersEvent`、`FMLPaths` 的形状高度相似，适配层基本是复制 + 改包名。真正需要单独处理的是：

- ForgeGradle 的依赖坐标与映射（official mappings）
- `mods.toml` 的 loader 版本范围（`[52,)`）
- mixin 配置文件名（`<modid>.mixins.json` 不变）

## 构建布局

```groovy
// settings.gradle
include 'common', 'neoforge', 'fabric', 'forge'
```

- `common` 用最"干净"的依赖编译：Minecraft + Brigadier（不含任何加载器），这样能保证它真的通用；
- 每个加载器子项目 `implementation project(':common')`，只写自己的入口与注册；
- 资源（`neoforge.mods.toml` / `fabric.mod.json` / `mods.toml`）按加载器分别放在子项目里；
- 测试：`common` 的纯 Java 部分跑 JUnit（CLI 自检已经覆盖大部分）。

版本矩阵：

| 加载器 | 版本 |
| --- | --- |
| Minecraft | 1.21.1 |
| NeoForge | 21.1.x |
| Forge | 52.0.x |
| Fabric Loader | ≥0.16 |
| Fabric API | 0.108.x+1.21.1 |

## 里程碑

| 阶段 | 内容 | 验收 |
| --- | --- | --- |
| M1 | NeoForge 跑通（当前） | 启动、注册、配方生效、热载 |
| M2 | 抽出 common + platform SPI | 本文件对应的重构，NeoForge 行为不变 |
| M3 | Fabric 适配 | Fabric 服务端能加载脚本、生成数据包 |
| M4 | Forge 适配 | 同 M3 |
| M5 | 三端共享测试 | 同一份脚本在三个加载器产出**逐字节相同**的数据包 |

M5 是这件事真正的护城河：**同一份 YAML 在三端行为一致**，这正是 KubeJS 现在给不了的。

## 风险

| 风险 | 应对 |
| --- | --- |
| Fabric 立即注册 vs 延迟注册的语义差 | 启动期编译已提前，注册时机天然满足 |
| Forge 1.21.1 的 ForgeGradle 配置复杂 | 先照官方 MDK 模板走，不引入 Architectury（它不支持 Forge 1.21） |
| 三家映射/包名差异导致 common 代码泄漏 | common 只允许依赖 `net.minecraft.*` 与 Brigadier，CI 里用依赖白名单检查 |
| 构建时间 ×3 | 只对 common 跑完整测试，加载器子项目只做编译 |
