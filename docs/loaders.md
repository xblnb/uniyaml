# Multi-loader support (NeoForge / Fabric / Forge)

## Why now

KubeJS ships only a NeoForge build for 1.21+. Players on Fabric 1.21.1 and Forge 1.21.1
have **no official KubeJS** today, which is the clearest gap we can fill in the same
window.

"Supporting three loaders" does not mean writing three copies of the mod. The goal is to
keep loader-specific code as small as possible and write shared logic once.

## Layering

```
core/                  pure Java: compilation, validation, datapack generation, contracts, expressions. No Minecraft dependency
script/ pack/ runtime/ shared Minecraft-facing code: ScriptManager, commands, PackResources, reload listener
platform/              SPI: the Platform interface plus CommonHooks (all loaders call the same hooks)
neoforge/  fabric/  forge/    entry point + registration + event wiring per loader
```

Rule of thumb: **if a class only uses `net.minecraft.*` and Brigadier, it belongs to the
shared code**. Only five things are loader-specific, and they are all behind the
`Platform` interface.

## Loader differences

| Concern | NeoForge | Fabric | Forge |
| --- | --- | --- | --- |
| Entry point | `@Mod` constructor | `ModInitializer#onInitialize` | `@Mod` constructor |
| Config directory | `FMLPaths.CONFIGDIR` | `FabricLoader.getInstance().getConfigDir()` | `FMLPaths.CONFIGDIR` |
| Item/block registration | `DeferredRegister.Items/Blocks` | `Registry.register(BuiltInRegistries.ITEM, id, ...)` | `DeferredRegister` (Forge flavour) |
| Pack injection | `AddPackFindersEvent` | `ResourceManagerHelper.registerBuiltinResourcePack` | `AddPackFindersEvent` |
| Resource reload | `AddReloadListenerEvent` | `ResourceManagerHelper.registerReloadListener` | `AddReloadListenerEvent` |
| Command registration | `RegisterCommandsEvent` | `CommandRegistrationCallback` | `RegisterCommandsEvent` |
| Server start | `ServerStartedEvent` | `ServerLifecycleEvents.SERVER_STARTED` | `ServerStartedEvent` |
| Current server | `ServerLifecycleHooks` | passed in by the event | `ServerLifecycleHooks` |
| Mappings | official Mojang | Yarn or official | official Mojang |

Key observation: **commands, PackResources, reload listeners and Brigadier are all common
Minecraft classes**, so `CommonHooks` and `ScriptPackResources` are shared by all loaders.

## Fabric feasibility check (2026-11-14, real machine)

On that machine `maven.neoforged.net` was unreachable, but **all three Fabric endpoints
worked**:

| Site | Result |
| --- | --- |
| `maven.fabricmc.net` (Loom / loader / API / mappings) | 200 |
| `meta.fabricmc.net` (version manifests) | 200 |
| Mojang official mappings and version files (Loom needs them) | downloadable |

Working combination (`fabric/` sub-build, reusing the root wrapper):

| Item | Value | Note |
| --- | --- | --- |
| Gradle | 8.9 (root wrapper) | Loom >= 1.9 needs 8.11+, so Loom is pinned to **1.7.4** |
| Loom | `fabric-loom 1.7.4` | resolves from `maven.fabricmc.net` |
| Loader | `0.20.1` | newest stable for 1.21.1 |
| Fabric API | `0.116.18+1.21.1` | |
| Mappings | **`loom.officialMojangMappings()`** | the deliberate choice: shared code uses mojmap, Yarn would mean two sets of names |

Build and run are real:

```
> Task :remapJar
> Task :build
BUILD SUCCESSFUL
```

```
[main/INFO] (uniyaml) UniYAML: Fabric entry starting (shared core probe)
[main/INFO] (uniyaml) UniYAML: shared compiler produced 2 directives, 0 diagnostics (same code across loaders)
[Server thread/INFO] (Minecraft) Done (3.475s)! For help, type "help"
```

**Conclusion**: `com.uniyaml.core` (compiler, validation, recipe schemas, contracts, event
compilation, variables) is **the same source with the same mojmap names** on both loaders;
no fork needed.

## Fabric status (v1 implemented, two game versions)

| Capability | Status | Note |
| --- | --- | --- |
| Build (1.21.1) | yes | Loom 1.7.4 + Gradle 8.9 + mojmap, loader 0.20.1 / API 0.116.18 |
| Build (1.20.1) | yes | `UNIYAML_MC=1.20.1`, loader 0.16.10 / API 0.92.2 |
| Final jars | yes | `uniyaml-fabric-1.21.1-<version>.jar` / `uniyaml-fabric-1.20.1-<version>.jar` |
| Item/block registration | yes | `Registry.register` immediately, including food/tool/hardness |
| Script compilation + datapack | yes | reuses `com.uniyaml.script` |
| Pack injection | yes | `MultiPackResourceManagerMixin` puts the virtual pack first |
| Recipe generation | yes | 1.21.1 real game `Loaded 1293 recipes`; 1.20.1 startup plus a 1175-entry snapshot |
| Hot reload | yes | `ResourceManagerHelper` plus tracked reloads |
| Commands | yes | Brigadier is common; `CommandRegistrationCallback` |
| Events (join/leave/death/break/use) | yes | Fabric API callbacks; 1.20.1 has no `AFTER_DAMAGE`, so `entity.hurt` uses `ALLOW_DAMAGE` |
| Variable persistence | yes | reuses `VariableStore` |
| Recipe probing | partial | Fabric has no `Recipe.CONDITIONAL_CODEC`; the command reports "unsupported" |
| Client assets (models/language) | yes | `CLIENT_RESOURCES` plus pre-generation; no missing-model warnings in game |
| Event cancellation | partial | most Fabric callbacks are not cancellable, so `cancel` has no effect |
| 1.20.1 item components | partial | 1.20.1 has no data components: `lore` / `glint` / `unbreakable` / `attributes` need a custom Item class and are not implemented yet |

### Where version differences live

Structural API differences (the ones a constant cannot solve) live in `src/compat/v1211`
and `src/compat/v1201` as **same-named classes**; the build picks one per target version:

| Class | Difference |
| --- | --- |
| `pack/ScriptPackResources` | 1.20.1 has no `PackLocationInfo` (implements `packId()`) and `PackMetadataSection` takes two arguments |
| `platform/RecipeDump` | 1.20.1 has no `RecipeHolder`, and `RecipeSerializer` has no `codec()` (no jsonText samples) |
| `script/RecipeRemover` | same; `RecipeManager.getRecipes()` returns `Recipe<?>` directly |
| `platform/ItemFactory` | 1.20.1 has no `DataComponents`; fire resistance only |
| `platform/BlockFactory` | pressure plate/button constructors differ; `FallingBlock` has no overridable `codec()` |
| `platform/ToolItems` | 1.20.1 tool constructors take explicit damage/speed |
| `compat/Ids` | `new ResourceLocation` vs `ResourceLocation.parse` |
| `compat/Registries` | `getHolder(id)` vs `getHolder(ResourceKey)` |
| `compat/Effects` | `MobEffectInstance` takes a `Holder` vs the effect itself |

Fabric API differences live in `fabric/src/compat/<version>` the same way.

Real-game log (`gradlew -p fabric runServer`, 1.21.1):

```
UniYAML: Fabric entry initialised
UniYAML: registered item uniyaml:ruby_apple (food 4/0.3)
UniYAML: registered 3 items and 1 block at startup
Loaded 1290 recipes
UniYAML: triggering post-startup resource reload (13 datapack files)
Loaded 1293 recipes
```

## Cross-loader consistency regression

"One script set produces the same datapack on both loaders" can be proven byte by byte,
not by eyeballing.

Every script reload writes `config/uniyaml/manifest.json`: a SHA-256 per resource sorted
by path, an overall hash and the recipe-filter signature. After running both loaders,
compare the two files:

```
$ .\tools\regression.ps1
offline manifest hash : 34fd33a151d58f7700b8aa9a545d020f936a9dd89ba15b03ce5f7ea27cf6514b
offline determinism   : OK
cross-loader identity : SKIPPED (the two runs used different script sets)
  neoforge scripts 36D43CF0...
  fabric   scripts DC631DC1...
```

- the first part is **offline determinism**: two consecutive `--manifest` runs over the
  same scripts must hash identically. This once failed: `BlockStateTemplates` built
  fence/wall multipart objects with `Map.of`, whose iteration order carries a per-JVM salt,
  so two `--emit` runs differed. It now uses the ordered `JsonObjects.object`;
- the second part needs one dev-server run per loader (to produce the runtime manifests);
- when the two script sets differ the script reports **SKIPPED** instead of hashing
  different inputs, which would only produce a fake "inconsistent" verdict.

Measured on 2026-11-14 (same script set): both manifests were **byte-identical** (1602
bytes, identical SHA-256), zero differences.

## Adapter sketch (Fabric)

```java
public final class UniYamlFabric implements ModInitializer {
    @Override
    public void onInitialize() {
        Platforms.set(new FabricPlatform());
        ((FabricPlatform) Platforms.get()).init();   // startup content registration
    }
}
```

```java
final class FabricPlatform implements Platform {
    @Override public Path configDir() { return FabricLoader.getInstance().getConfigDir(); }
    @Override public MinecraftServer currentServer() { return currentServer; }  // recorded on SERVER_STARTED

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

Note that Fabric registration is **immediate** and must happen inside `onInitialize`; it
cannot be deferred to server start. That differs from NeoForge's `DeferredRegister`, but
our "compile at startup" timing matches it exactly.

## Adapter sketch (Forge)

Forge 1.21.1 differs from NeoForge mainly in package names and dependencies:

```java
@Mod(UniYamlCommon.MOD_ID)
public final class UniYamlForge {
    public UniYamlForge() {
        Platforms.set(new ForgePlatform());
        ((ForgePlatform) Platforms.get()).init(FMLJavaModLoadingContext.get().getModEventBus());
    }
}
```

Because NeoForge is a fork of Forge, `DeferredRegister`, `AddPackFindersEvent` and
`FMLPaths` are shaped very similarly, so the adapter is mostly copy plus package renames.
What really needs care:

- ForgeGradle dependency coordinates and mappings (official mappings);
- the loader version range in `mods.toml`;
- the mixin config file name (`<modid>.mixins.json` is unchanged).

## Build layout

The shared code is the root project; loaders are subprojects built with the same wrapper:

```bash
./gradlew build              # NeoForge jar
./gradlew -p fabric build    # Fabric jar (UNIYAML_MC selects 1.20.1 or 1.21.1)
```

- the shared code is compiled against Minecraft plus Brigadier only, which keeps it
  genuinely loader-neutral;
- each loader subproject depends on the root output and only adds its entry point and
  registration;
- resources (`neoforge.mods.toml` / `fabric.mod.json` / `mods.toml`) live in the matching
  project;
- tests: the pure-Java part is covered by the CLI self-checks (`--conformance`,
  `--diag-check`, and friends).

Version matrix:

| Loader | Version |
| --- | --- |
| Minecraft | 1.21.1 (1.20.1 via `UNIYAML_MC`) |
| NeoForge | 21.1.x |
| Forge | 52.x (1.21.1; builds and ships in the release) |
| Fabric Loader | >= 0.16 |
| Fabric API | 0.108.x+1.21.1 |

## Milestones

| Stage | Content | Acceptance |
| --- | --- | --- |
| M1 | NeoForge working (done) | start, register, recipes take effect, hot reload |
| M2 | extract the platform SPI (done) | refactor; NeoForge behaviour unchanged |
| M3 | Fabric adapter (done) | a Fabric server loads scripts and generates the datapack |
| M4 | Forge adapter (done for 1.21.1) | builds and packages `uniyaml-forge-1.21.1-*.jar` |
| M5 | shared cross-loader tests (partly done) | one script set yields **byte-identical** datapacks on all loaders |

M5 is the real moat here: **the same YAML behaves identically on every loader**, which is
exactly what KubeJS cannot offer today.

## Event matrix

Events are the one place where the three loaders genuinely differ, because each loader registers
callbacks its own way. The YAML is identical; the wiring is not. Every event declares the loaders
that actually dispatch it (`EventRegistry.loadersFor`), and `/uniyaml status` prints the same table.

| Event | NeoForge | Fabric | Forge | Cancellable |
| --- | --- | --- | --- | --- |
| `player.logged_in` | yes | yes | yes | no |
| `player.logged_out` | yes | yes | yes | no |
| `player.respawn` | yes | yes | yes | no |
| `player.death` | yes | yes | yes | yes |
| `player.chat` | yes | yes | yes | yes |
| `block.right_clicked` | yes | yes | yes | yes |
| `block.break` | yes | yes | yes | yes |
| `block.placed` | yes | yes | yes | yes |
| `block.left_clicked` | yes | yes | yes | yes |
| `block.farmland_trampled` | yes | yes | yes | yes |
| `item.right_clicked` | yes | yes | yes | yes |
| `item.crafted` | yes | yes | yes | no |
| `item.smelted` | yes | yes | yes | no |
| `entity.hurt` | yes | yes | yes | yes |
| `entity.death` | yes | yes | yes | no |
| `entity.spawned` | yes | yes | yes | yes |
| `player.advancement` | yes | yes | yes | no |
| `chest.opened` | yes | yes | yes | no |
| `chest.closed` | yes | yes | yes | no |
| `level.loaded` | yes | yes | yes | no |
| `level.unloaded` | yes | yes | yes | no |
| `player.dimension_changed` | yes | yes | yes | no |
| `item.picked_up` | yes | yes | yes | yes |
| `item.dropped` | yes | yes | yes | yes |
| `level.explosion` | yes | yes | yes | no |
| `player.tick` | yes | yes | yes | no |
| `player.sleep` | yes | yes | yes | no |
| `server.stopping` | yes | yes | yes | no |
| `level.tick` | yes | yes | yes | no |
| `server.started` | yes | yes | yes | no |

Fabric's own API has no callback for eleven of these (placement, farmland trampling, crafting,
smelting, entity join, advancement, container open/close, pickup, drop, explosion), so they are
filled by the mixins in abric/src/main/java/com/uniyaml/mixin; the table above is what actually
dispatches, not what the loader offers.

Cancellation is still loader-dependent: on Fabric only lock.farmland_trampled and
entity.spawned can cancel (the mixin cancels the vanilla call); the other mixin-backed events are
observable but a cancel there is a no-op. NeoForge and Forge keep the full semantics.

When a script subscribes to an event the current loader does not dispatch, the reload reports
**UY161** instead of silently never firing.

Regression guard: `tools/lint.ps1 --events-matrix-check` keeps the declared matrix consistent
(no event without a loader, no unknown loader name, `block.placed` may not claim Fabric, and every
declared property has a sample value).

## Risks

| Risk | Mitigation |
| --- | --- |
| Fabric immediate registration vs deferred registration | startup compilation already happens early, so the timing fits |
| Forge 1.21.1 needs more ForgeGradle setup | follow the official MDK template; no Architectury (it does not support Forge 1.21) |
| mapping/package differences leaking into shared code | shared code may only depend on `net.minecraft.*` and Brigadier, enforced by a dependency whitelist in CI |
| three times the build time | full tests run on the shared code only; loader subprojects just compile |
