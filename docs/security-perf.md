# 1.21.1 NeoForge: performance and code-safety audit

> Scope: **1.21.1 / NeoForge 21.1.251** (the release target).
> Other loaders and 1.20.1 are deferred until after release; their code stays in the
> repository but is not covered by these conclusions.
>
> Method: source review + offline self-checks (`tools/lint.ps1`) + real game log
> (`runs/verify-server.log`, 63 mods / 14972 recipes / 25 scripts, 2026-11-21 21:21).

## 1. Safety and stability

| ID | Issue | Severity | Status |
| --- | --- | --- | --- |
| S1 | **resource ids allowed `..`, so files could be written outside the `--emit`/`--pack` target** | high | **fixed** |
| S2 | `/uniyaml reload <file>` accepted any path (readable outside the scripts directory) | medium | **fixed** |
| S3 | event-binding map read/written across threads without synchronization (reload thread writes, server thread reads) | medium | **fixed** |
| S4 | `ScriptData` bulk delete without holding the lock (compound operation on a `synchronizedMap`) | medium | **fixed** |
| S5 | `..` in `datapack:` paths already rejected (UY025) | — | existing, confirmed |
| S6 | command permissions: every `/uniyaml ...` requires permission level 2 | — | existing |
| S7 | SnakeYAML uses `SafeConstructor` (no arbitrary class instantiation); alias/nesting limits are on | — | existing |
| S8 | `!include` / `extends` allow absolute paths and `..` | low (trade-off) | documented, unchanged |
| S9 | the script pack sits on top and overrides same-named vanilla resources, `PackSource.DEFAULT` (players can disable it in the pack list) | low (design) | documented |

### S1 details (the most tangible finding)

The old regex (7 copies of it) was `^[a-z0-9_.-]+:[a-z0-9_./-]+$`; `[a-z0-9_./-]`
contains `.`, so `..` was valid. Ids are turned into paths directly:

```yaml
recipes:
  "uniyaml:../../../../../../escaped_outside":
    type: minecraft:crafting_shapeless
    ingredients: [minecraft:stone]
    result: {item: minecraft:stone, count: 1}
```

Measured before the fix: `.\tools\lint.ps1 --emit x-lint\escape\out2 <file>` wrote the
file to **`escaped_outside.json` in the project root** (rather than inside `out2`).

After the fix:

```
error[UY021]: recipe id `uniyaml:../../../../../../escaped_outside` is invalid
wrote 0 datapack files to ...\x-lint\exploit-out
```

Three layers:

1. `com.uniyaml.core.ResourceId.PATTERN`: namespace is not `.`/`..`; the path contains no
   `..`; every segment is non-empty. Seven validators use it (recipes, loot,
   advancements, items/blocks, worldgen, recipe-removal rules, contracts);
2. `LintMain.writeFiles`: `normalize()` before writing and the result must stay inside
   the target directory, otherwise the whole write fails (last line of defence);
3. `--safety-check`: 10 assertions lock the behaviour in, including the end-to-end
   "escaping id writes no file" case.

In game this path only exists inside the virtual pack and never touches disk; the risk
surface is **CLI/CI** exporting a datapack for third-party scripts.

### S3/S4 details (concurrency)

- The reload listener runs on Minecraft's reload thread while events are dispatched on
  the server thread. `EventBindings` was a bare `LinkedHashMap`: when `/reload` collided
  with a player login, `List.copyOf(list)` inside `get()` could race a concurrent `add`
  and throw a CME. All reads and writes are now `synchronized`, and `get()` copies the
  snapshot under the lock.
- `ScriptData` uses `Collections.synchronizedMap`, but `entrySet().removeIf(...)` is a
  compound operation and must hold the same lock; `synchronized (files)` was added.
  `paths()` already snapshotted under the lock.

## 2. Performance

Measured (63 mods, 14972 recipes, 25 scripts):

| Metric | Value |
| --- | --- |
| Server `Done` | **1.94 s** |
| Compiling 25 script files | **18 ms** (no compile-cache hits) |
| Exporting 14972 recipes | **182 ms** (encodes only `uniyaml:` recipes plus the first sample per type: 170 JSON documents) |
| Resource reload (vanilla flow) | about 2 s (Minecraft's own cost) |
| Incremental work per tick | three early-exit checks (below) |

The three per-tick hooks (`NeoForgeEventHooks.onServerTick`) are all **constant time**:

| Call | Cost |
| --- | --- |
| `RecipeDump.tick` | returns immediately once `written` is true (one write per launch) |
| `RecipeRemover.onServerTick` | returns immediately without `recipe_remove` rules; with rules `getRecipes().size()` is O(1) on the `byName.values()` view (checked against the 1.21.1 `RecipeManager` source), then one signature comparison |
| `VariableStore.flushIfDirty` | returns immediately when clean |

Event hot path: the `level.tick` event is **declared but not wired** (noted in the
README), so there is no per-tick dispatch cost; other events dispatch at their natural
frequency and `EventRuntime` returns immediately when nothing is bound.

Memory: the recipe snapshot (14972 entries) is about 8.6 MB of strings and
`universe.json` about 7 MB; both are **one-time startup artifacts**. What stays resident
afterwards is only the generated part of `ScriptData` (a few hundred files).

### Still optimizable (not release blockers, sorted by return on effort)

| ID | Item | Impact | Suggestion |
| --- | --- | --- | --- |
| P1 | `PackIndex.list()` walks the whole table and builds a new map on every call | a few hundred files in the virtual pack; not measurable | prebuild `Map<prefix, List<path>>` per directory for future large packs |
| P2 | startup rewrites `registry.json` (2.8 MB) / `universe.json` (7 MB) / `names.en_us.json` (0.6 MB) in full every time | one-time, not timed separately | follow `RecipeDump` and use a "mod signature + recipe count" sidecar cache |
| P3 | `RecipeFilters.signature()` builds a small string every tick | negligible | cache on rule change |
| P4 | `PackIndex.of` copies every string into a `byte[]` | irrelevant for small packs | lazy encoding plus a cache |

## 3. Reproducing

```powershell
.\tools\lint.ps1 --safety-check      # 10 path-safety assertions
.\tools\lint.ps1                     # example corpus (18/21 pass, 3 are intentionally broken demos)
.\tools\lint.ps1 --version-check     # 1.20.1 / 1.21.1 syntax differences (kept, not a release blocker)
.\tools\typecheck.ps1                # compile against real MC/NeoForge classes (172 files)
.\gradlew.bat build --offline
```

Real-game regression (needs the 63-mod instance): start the server under `runs\server`
and confirm `UY038`/`UY048` are 0, `Done` is around 2 s, and the line
`UniYAML: 25 script files active` appears.

## 4. Change list

- new `core/ResourceId` (single source of truth for id validation) plus `--safety-check`
- 7 id regexes replaced by `ResourceId.PATTERN`: recipes, loot, advancements,
  items/blocks, worldgen, recipe-removal rules, contracts
- `LintMain.writeFiles` gained a directory-escape guard
- `ScriptManager` single-file reload is restricted to the scripts directory (`UY011`)
- `EventBindings` locks every read and write; `ScriptData` bulk delete holds the lock
