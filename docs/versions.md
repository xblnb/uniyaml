# Version support: 1.20.1 and 1.21.1

UniYAML targets **3 loaders x 2 versions** (NeoForge / Fabric / Forge on 1.20.1
and 1.21.1). This page covers **datapack syntax differences** only, which are
decided by `com.uniyaml.core.McVersion`; loader differences live in
[loaders.md](loaders.md).

## In one sentence

The same YAML with a different target version produces different **directory
names, item-stack field names and pack format numbers**; validation, completion
and diagnostics keep using one rule set.

```powershell
.\tools\lint.ps1 --target 1.20.1 --emit build\datapack-1.20.1 examples\scripts
.\tools\lint.ps1 --version-check        # self-check of both versions
```

## Differences

| Item | 1.20.1 | 1.21.1 | Code |
| --- | --- | --- | --- |
| Datapack format | 15 | 48 | `McVersion.dataPackFormat()` |
| Resource pack format | 15 | 34 | `McVersion.resourcePackFormat()` |
| `pack.mcmeta` | `pack_format` only | also `supported_formats: {34..48}` | `PackMeta` |
| Recipe directory | `recipes/` | `recipe/` | `McVersion.dir("recipe")` |
| Advancement directory | `advancements/` | `advancement/` | `McVersion.dir("advancement")` |
| Loot directory | `loot_tables/` | `loot_table/` | `McVersion.dir("loot_table")` |
| Predicate / item modifier / function | `predicates/` `item_modifiers/` `functions/` | `predicate/` `item_modifier/` `function/` | same |
| Tag directories | `tags/items/` `tags/blocks/` `tags/fluids/` `tags/entity_types/` | `tags/item/` `tags/block/` `tags/fluid/` `tags/entity_type/` | `McVersion.tagKind(...)` |
| Item-stack id field | `{"item": "minecraft:stone"}` | `{"id": "minecraft:stone"}` | `McVersion.stackKey()` |
| Loot `random_sequence` | not written (conservative) | written | `McVersion.writesRandomSequence()` |
| Data-driven enchantments | no such registry | `enchantment/` | `datapack:` passes it through; the game ignores it on 1.20.1 |

`worldgen/`, `dimension/`, `damage_type/` and `structure/` use the same paths on
both versions and are not rewritten.

## Why item stacks need special handling

1.20.5 changed the `ItemStack` codec from `{"item": ..., "count": ...}` to
`{"id": ..., "count": ..., "components": {...}}`. This affects more than recipes:

- recipe `result` / `results[]`;
- advancement `display.icon`;
- modded recipe shorthands (`assembly:`, `results:`, ...), which all go through
  `RecipeSugar`'s `stackResult()`.

On the input side `{"item": ...}` / `{"tag": ...}` did **not** change, so
ingredients are written the same way on both versions.

## Path rewriting for `datapack:`

Authors may write `loot_tables/` from 1.20.1 docs or `loot_table/` from 1.21 docs.
Both are accepted; the output uses the **target version**:

| Input (shorthand or full path) | Output (1.21.1) | Output (1.20.1) |
| --- | --- | --- |
| `loot_table/blocks/x` | `data/<ns>/loot_table/blocks/x.json` | `data/<ns>/loot_tables/blocks/x.json` |
| `loot_tables/blocks/x` | `data/<ns>/loot_table/blocks/x.json` | `data/<ns>/loot_tables/blocks/x.json` |
| `tags/item/x` or `tags/items/x` | `.../tags/item/x.json` | `.../tags/items/x.json` |

Implemented by `DatapackSchema.adaptPath()`: directory segments of
`data/<ns>/<dir>/...` follow the target version; `assets/` is never touched
(resource pack paths are identical on both versions).

## How the version is detected in game

Platform entries call `CommonHooks.detectTargetVersion()`, which reads the real
version from `SharedConstants.getCurrentVersion().getName()`, falling back to
1.21.1. A single jar therefore never mixes syntaxes: on 1.20.1 it produces 1.20.1
directory names.

## Self-check

`--version-check` compiles the same minimal script for both targets and asserts:

```
[1.20.1] 4 files
  [OK]   recipe directory recipes/        [OK]   result uses the item field
  [OK]   advancement directory advancements/  [OK]   datapack format 15
  [OK]   loot directory loot_tables/      [OK]   no supported_formats
  [OK]   tag directory tags/items/
[1.21.1] 4 files
  ... (singular directories / id / 48 / supported_formats)
[OK]   1.21 shorthand is rewritten to plural on 1.20.1
[OK]   1.20 shorthand is rewritten to singular on 1.21.1
```

End-to-end equivalence: after `--emit` for both versions the file **sets are
identical** (71 files), only directory names and stack fields differ. This makes
sure "a version is not supported" can never silently become "a few files are
missing".

## Runtime

| Version | Compile | Run |
| --- | --- | --- |
| 1.21.1 | Java 21 | Java 21 |
| 1.20.1 | Java 21 (pattern switch / records in the source) | Java 21 (Minecraft 1.20.1 runs on Java 21) |
