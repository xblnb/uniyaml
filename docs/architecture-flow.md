# How it runs underneath (flow diagram and evidence for each step)

This page covers **runtime only**: from game start to scripts taking effect, and on to
precompile mapping its verdict back to source lines. Compile-time behaviour
(`LintMain` validation/export) lives in the README and [versions.md](versions.md).

## 1. Overview

```mermaid
flowchart TD
    subgraph BOOT["1. Startup (runs once)"]
        A1["@Mod / onInitialize"] --> A2["CommonHooks.detectTargetVersion()<br/>McVersion.current"]
        A2 --> A3["ContentBootstrap.load(scripts)<br/>only items / blocks"]
        A3 --> A4["DeferredRegister<br/>items and blocks"]
        A3 --> A5["StartupContent.set()<br/>worldgen ids kept for later validation"]
    end

    subgraph PACK["2. Virtual datapack (how content reaches the game)"]
        B1["ScriptData<br/>path -> JSON"] --> B2["ScriptPackResources<br/>thin PackResources shell"]
        B2 --> B3["PackIndex<br/>path resolution and list semantics"]
        B3 --> B4["AddPackFindersEvent<br/>required=true, Position.TOP"]
    end

    subgraph RELOAD["3. Resource reload (scripts <-> vanilla listeners)"]
        C1["/reload or AddReloadListenerEvent"] --> C2["ScriptReloadListener.apply"]
        C2 --> C3["ScriptResolver<br/>!include / extends / vars"]
        C3 --> C4["ScriptCompiler<br/>directive validation, per-file isolation"]
        C4 --> C5["DatapackEmitter<br/>recipes/loot/advancements/tags/worldgen"]
        C5 --> C6{"content hash changed?"}
        C6 -- yes --> C7["trigger reloadResources once more<br/>so later vanilla listeners see the new content"]
        C6 -- no --> C8["no extra reload"]
    end

    subgraph TICK["4. Every tick (constant time)"]
        D1["RecipeDump.tick<br/>first snapshot write"]
        D2["RecipeRemover.onServerTick<br/>acts only when count + signature change"]
        D3["VariableStore.flushIfDirty<br/>writes only when dirty"]
    end

    subgraph RUN["5. Runtime"]
        E1["EventRuntime.dispatch<br/>real event -> condition -> action"]
        E1 --> E2["Templates.render<br/>${player.x} / ${vars.x}"]
        E1 --> E3["Actions<br/>message / give / effect / run_command"]
    end

    subgraph PRE["6. Precompile (no client, exits when done)"]
        F1["runServer -Pprecompile"] --> F2["force reloadResources and wait for completion"]
        F2 --> F3["expected: ScriptData data/... paths -> ids"]
        F2 --> F4["actual: RecipeManager / AdvancementManager<br/>/ ReloadableServerRegistries.getKeys / tag registries"]
        F3 --> F5["difference = content the game did not accept"]
        F4 --> F5
        F2 --> F6["logs kept: WARN/ERROR mentioning our ids or uniyaml_scripts"]
        F5 --> F7["map back to YAML file:line:column (UY120/UY121)"]
        F6 --> F7
        F7 --> F8["last-run.diag / last-run.json<br/>exit code 0 or 2"]
    end

    A1 -.->|"construction"| B4
    B4 -.->|"the first reload sees what existed at construction"| C1
    C7 --> C1
    C2 --> D1
```

## 2. Key design decisions (why each step looks like this)

| Step | Why | Evidence/code |
| --- | --- | --- |
| Startup only takes `items`/`blocks` | registration can only happen during mod construction; recipes/tags belong to the data phase | `ContentBootstrap`, `NeoForgePlatform.init` |
| Content goes into a virtual pack instead of disk | `/reload` only reads datapacks; writing to disk needs a restart | `ScriptPackResources` + `AddPackFindersEvent` |
| Pack is `required=true` and `Position.TOP` | it must always be enabled and outrank same-named vanilla/mod resources (that is what makes recipe overrides work) | `ScriptPackFinder` |
| Index rebuilds lazily on `ScriptData.version()` | the pack is constructed before scripts run, so a construction-time snapshot would stay empty | `ScriptPackResources.index()` |
| One extra reload | NeoForge orders mod listeners after vanilla, so the first pass cannot see the recipes we just generated | `ScriptReloadListener`'s `FOLLOW_UP` |
| Only constant-time work per tick | with 15k recipes, a full scan every tick is not an option | `RecipeDump.tick` / `RecipeRemover` / `VariableStore` |
| Precompile waits for `reloadResources` | otherwise it compares against a world from before scripts loaded, which is missing everything | `CommonHooks.precompileIfRequested` |
| Verdict is a set difference, not log text | vanilla often warns about a bad recipe and silently drops it, so logs miss cases | `RealRunReport.build` |
| Logs keep only WARN/ERROR mentioning our ids | users do not need us to relay other mods' logs | `RealRunReport` filter |

## 3. Full path of one edit, from YAML to the game

```
config/uniyaml/scripts/*.yaml
  └─ ScriptResolver        !include / extends / vars / ${}
      └─ ScriptCompiler    directive validation (UY001..UY116); one bad file disables that file only
          └─ per-directive compilers   recipes / loot / advancements / tags / worldgen / events
              └─ ScriptData            path -> JSON (in memory)
                  ├─ ScriptPackResources -> game datapack (data/ and assets/ exposed separately)
                  ├─ resource reload      vanilla loaders parse it for real (recipe manager, loot registry, ...)
                  └─ precompile           expected vs actual + logs -> last-run.diag (mapped back to the lines above)
```

## 4. Precompile criteria

| Layer | Who decides | Can catch |
| --- | --- | --- |
| editor/CLI | our directive rules | syntax, fields, types, templates, includes, references (given a snapshot) |
| codec (removed, historical only) | Minecraft codecs | JSON shape/type; cannot see tags, id clashes, loader conditions |
| **precompile (real game)** | the game's own loaders | all of the above plus field semantics, unknown items, param sets, mod-load-time rewrites |

Precompile is not "a faster lint"; it is the only layer that can answer **"did the game
actually accept this"**.
