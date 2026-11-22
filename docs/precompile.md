# Precompile: no client, and the game points back at your source line

The editor checks "the rules we defined"; when the game rejects content it uses
**its own loaders**. When the two disagree there is one way to settle it: make a
real JVM load the content.

**Precompile** is the smallest form of that: no client, no window, no resource pack
textures, it loads everything and exits by itself. Only conclusions that can point
at our script content are kept, mapped back to `file:line:column`:

```
error[UY120]: the game did not load recipe `uniyaml:zz_bad`  --> zz-verify.yaml:3:3
  = game says: [RecipeManager/]: Parsing error loading recipe uniyaml:zz_bad
error[UY121]: the game reported our content `uniyaml:modify/minecraft_blocks_iron_ore_3`
  --> community-03-loot.yaml:135:9
  = game says: Couldn't parse element ... Unknown registry key ... minecraft:copper_nugget
```

Other mods' log lines never become conclusions; read `logs/latest.log` yourself if
you want the full log.

## One click in the editor (recommended for players)

No command line needed: run **UniYAML: Precompile** (`Ctrl+Alt+P`) from the VS Code
command palette.

It starts a windowless server from **your own instance's** NeoForge profile (no
rendering, no resource packs), then writes whatever the game actually rejected into
the **Problems panel**, pointing at the YAML line:

- progress appears in a notification and can be cancelled at any time;
- the raw game log goes to the output channel **UniYAML Precompile**;
- the world lives in `<instance>/.uniyaml-precompile` and is deleted afterwards;
  `eula.txt` is created only when missing;
- exit code 0 with no differences means "precompile passed"; otherwise it reports the
  number of problems and jumps to Problems.

It runs the same flow and writes the same `last-run.json` as the other two entries:

| Entry | Who | Prerequisite |
| --- | --- | --- |
| VS Code command `UniYAML: Precompile` | players / pack authors | the extension plus a NeoForge instance |
| `tools/precompile.ps1 -Instance <instance>` | developers with the repo | repo + PowerShell |
| `gradlew runServer -Pprecompile` | contributors / CI | repo + Gradle build |

## How to run it

```powershell
.\gradlew.bat runServer -Pprecompile      # dev side (real JVM + all mods, no client)
.\tools\precompile.ps1 -Instance <inst>    # player/pack side: assembles the instance, does not reimplement loading
.\tools\precompile.ps1 -Instance <inst> -DryRun   # only print how it would launch
```

Outputs and exit codes:

| File / behaviour | Content |
| --- | --- |
| `config/uniyaml/last-run.diag` | `error[UY120/UY121]` + `--> file:line:column` |
| `config/uniyaml/last-run.json` | machine readable: `ok / expected / problems / logHits / entries[{kind,id,file,line,message}]` |
| exit code | `0` = the game accepted everything; `2` = content was dropped or an error points at us |
| console | only the mapped conclusions, not the whole game log |

## Criteria

| Criterion | How it is computed |
| --- | --- |
| Difference | expected = id for every `data/...` path we generated in `ScriptData`; actual = `RecipeManager.getRecipes()` / `ServerAdvancementManager.getAllAdvancements()` / `ReloadableServerRegistries.getKeys(LOOT_TABLE)` / `BuiltInRegistries.*.getTagNames()` |
| Logs | keep only lines that mention a generated id or `uniyaml_scripts`, are WARN/ERROR, and do not come from our own logger |

Mapping: first look for the line where the id appears in the source file; when the
origin is unknown (aggregated output) search the script root. If nothing matches, point
at line 1 of the file — pointing at the file beats pretending to be precise.

## Measured (63 mods, `runs/server`)

| Scenario | Result |
| --- | --- |
| Inject a recipe with an unknown item | `UY120 uniyaml:zz_bad --> zz-verify.yaml:3:3`, exit code 2 |
| Fix it | `expected=190 problems=0 logHits=0`, exit code 0 |
| Real problems caught during development | `create:pressing` rejects `processing_time`; a `loot.modify` sub-table used the nonexistent `minecraft:generic`; a recipe patch pointed `to` at a missing item |

## Performance / OOM / save-file safety

Precompile is really **starting a headless server**, so treat it like one.

### Performance (63 mods, measured)

| Stage | Measured |
| --- | --- |
| JVM + mod loading -> `Done (6.6s)` | 6.6 s |
| Forced data reload + comparison + report | 4.0 s (`precompile total 4002 ms`) |
| Whole process (including Gradle/launcher) | finishes within 44 s |

- no client, no resource pack, no window: `--nogui` plus the server launch target;
- `-XX:+UseSerialGC -XX:TieredStopAtLevel=1 -Xshare:auto`: a short-lived process does
  not need throughput; faster startup and less memory;
- **no `saveAllChunks`**: exit directly, skipping the final world write (the old
  `halt(false)` path saved the world).

### OOM

| Measure | Effect |
| --- | --- |
| `-Xmx`: `-MaxHeapMb`, default 2–8 GB based on free physical memory (free/3) | 60+ mods need headroom without eating the machine |
| `-XX:+ExitOnOutOfMemoryError` | exit immediately with a code instead of thrashing in swap for minutes |
| `-XX:MaxMetaspaceSize=1g` | fail fast if mod metaspaces run away |
| Exit path: flush then `Runtime.halt(code)` | `System.exit` runs NeoForge/ModLauncher shutdown hooks and **hangs in practice** (the log says "exit code 0" while the JVM stays alive); halt skips hooks and saves nothing |

### Save-file safety

| Measure | Note |
| --- | --- |
| `--universe <instance>/.uniyaml-precompile --world precompile` | the world goes to a throwaway directory, never `saves/` or the dev `runs/server/world` |
| launch with that directory as cwd | reads the `server.properties` we write (flat, no structures, `sync-chunk-writes=false`) |
| delete the directory afterwards | `-KeepWorld` keeps it for debugging; the Gradle path stays under `runs/server/` (gitignored) |
| `eula.txt` | created only when missing, and only the one we created is removed |

Measured: across one precompile, `runs/server/world` kept the mtime of an earlier run
(23:15:15); this run (23:53) never wrote to it.

## Boundaries

- Resource-pack issues (missing models, language, textures) are not part of the
  verdict: they do not make the datapack fail to load;
- worldgen only enters registries after a restart, so precompile compares only what is
  loaded;
- `precompile.ps1` relies on the NeoForge version profile and `libraries/` already
  installed in the instance.
