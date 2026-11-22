# Default checks: as trustworthy as a spell checker

The three built-in checks — **reference integrity (UY040/UY041), dead-end items
(UY042), circular dependencies (UY043)** — are on by default, point at a concrete
YAML line and column, and use the same decision inside the editor and in game.

This page records their boundaries: when they fire, how false positives are
avoided, the latency budget, and why "offline" and "in game" agree.

## When they apply

| Check | Input | Available |
| --- | --- | --- |
| Reference integrity | registry snapshot `config/uniyaml/registry.json` | after the server has started once |
| Dead-end items | recipe baseline `config/uniyaml/recipes.json` plus `recipe_remove` in scripts | same |
| Circular dependencies | recipe baseline plus new `recipes` from scripts | same |

Without a snapshot nothing is reported — **silence beats guessing**. The CLI
discovers snapshots by path:

```
config/uniyaml/scripts/...  ->  loads registry.json / recipes.json / contracts/ from the same folder
```

So a player running `.\tools\lint.ps1` in the instance directory (or the editor's
LSP) needs no arguments.

## Six false-positive guards

1. **Ids declared in scripts count as known** (`DeclaredIds`): ids written by
   `items:` / `blocks:` / `tags:` / `datapack:` in the same compilation are never
   reported as missing references. The editor scans the whole script directory and
   merges in the current document's **unsaved** content.
2. **`#tag` is checked as a tag**: `ingredients: ["#c:ingots"]` is looked up as a tag,
   never as an item id.
3. **Only new cycles are reported**: cycles already present in the baseline are not
   repeated, otherwise every unrelated recipe would resurface old ones as noise.
4. **Removal with a replacement is fine**: after `recipe_remove`, if another recipe
   still produces the item, UY042 stays quiet.
5. **A BOM is not content**: Notepad writes a UTF-8 BOM by default; it is stripped on
   read, so `unknown directive \uFEFFitems` never happens.
6. **Wording does not blame you**: missing from the snapshot does not mean misspelled.
   The hint says the snapshot comes from the last launch, and freshly declared items or
   newly installed mods appear after a restart.

## Latency budget

The editor path targets **p95 < 100 ms** (`tools/latency.ps1`, 1290 real baselines):

```
recipes=10  · didOpen 53 ms · didChange min 5 ms · median 7 ms · p95 12 ms · max 12 ms
recipes=200 · didOpen 31 ms · didChange min 15 ms · median 20 ms · p95 29 ms · max 29 ms
budget (p95 < 100 ms): OK
```

How: on each publish the LSP only sets declared ids, compiles the current document
and runs topology analysis; `registry.json` / `recipes.json` / `contracts/` are
cached by mtime and re-read only when changed. Declared ids for the script directory
are rescanned only at startup and on save.

## Compiler == in game

Both sides call the same core: `ScriptCompiler` -> `RecipeValidator` (including
reference checks) -> `DatapackEmitter` -> `TopologyAnalyzer`. Only the **inputs**
differ, and they are aligned:

| Input | In game | CLI | Editor |
| --- | --- | --- | --- |
| Registry snapshot | exported at startup | auto-loaded | auto-loaded (mtime) |
| Recipe baseline | exported at last startup | auto-loaded | auto-loaded (mtime) |
| Declared ids | scanned before reload | scanned before compile | scanned at startup/save plus current document |
| Contracts | `contracts/` | auto-loaded | auto-loaded |

With the shared corpus (`examples/parity/`) the real game log and `lint.ps1` output
are **identical line by line** (`UY040 bad.yaml:4:19`, `UY003 bad.yaml:7:5`,
`UY043 cycle.yaml:2:3`, `UY063 declared.yaml:1:1`).

**Diagnostics that only exist at runtime** (not part of the compiler, and therefore
not shown in the editor):

| Code | Why |
| --- | --- |
| `UY029` | item/block definition differs from startup (needs to know what was registered) |
| `UY064` | worldgen changed and needs a restart (needs startup state) |
| `UY090` | datapack JSON shape is wrong (advancement without criteria, loot_table without pools, tags without values, ...) |
| `UY092` | a tag item/block/fluid is missing from the registry snapshot |
| `UY093` | referenced enchantment/attribute/advancement/function/loot table is missing from `universe.json` |
| `UY100` | advancement id / title / icon / parent is invalid |
| `UY101` | an advancement definition must be a mapping |
| `UY102` | advancement criteria missing or trigger invalid |
| `UY103` | advancement rewards field invalid |
| `UY010` | directive execution failed (needs a real event/server) |
| `UY110` | include / extends file is missing or unreadable |
| `UY111` | circular include |
| `UY112` | include / extends deeper than 32 levels |
| `UY113` | file variable undefined with no default (`vars.x` / `pvar.x` and runtime templates under `on:` do not count) |
| `UY114` | circular extends |
| `UY115` | `extends` value is not a path or a list of paths |
| `UY116` | `vars` is not a mapping |

## Regression checks

```powershell
.\tools\lint.ps1 --diag-check      # 7 cases: BOM, declared ids, position precision, new/old cycles, UY042 replacement
.\tools\lint.ps1 --refs            # unit self-check for reference checks
.\tools\lsp-ref-check.ps1          # in the editor: unknown item reported, declared one not, position on the value
.\tools\latency.ps1                # p95 < 100 ms budget
```

Real-game consistency uses the `examples/parity/` corpus: copy it into
`config/uniyaml/scripts/`, start the server once, and compare the `UY0xx` lines in the
log with `lint.ps1` output from the same directory.
