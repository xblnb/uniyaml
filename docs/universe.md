# universe.json: one snapshot of everything, written after startup

After a server has started once, UniYAML writes `config/uniyaml/universe.json`: a
single file with the data **the editor does not get from anywhere else** but
completion, validation and analysis need.

## Contents

| Field | Content | Used for |
| --- | --- | --- |
| `meta` | game version, loader, export time | deciding whether the snapshot is stale |
| `registries` | ids of every dynamic registry (enchantment, attribute, mob effect, damage type, biome, structure, dimension, worldgen, ...); 130 measured | cross-registry completion and reference checks |
| `loot_tables` | loot table id -> original JSON (1818 measured) | editing existing tables, drop previews |
| `files.advancement` | advancement id list | `parent` completion and validation |
| `files.function` | function id list | reward-function reference checks |
| `files.structure` | structure id list | structure references |

The file can reach a few MB (about 2.1 MB with Create installed). It is written
once at startup; the editor loads it lazily based on mtime.

## Where the editor already uses it

| What you write | Completion source |
| --- | --- |
| `attribute:` | `registries.attribute` (e.g. `minecraft:generic.max_health`) |
| `enchantment:` | `registries.enchantment` |
| `effect:` / `mob_effect:` | `registries.mob_effect` |
| `damage_type:` | `registries.damage_type` |
| `biome:` | `registries.biome` |
| `structure:` | `registries.structure` |
| `parent:` | `files.advancement` |
| `loot_table:` / `table:` | `loot_tables` |

A reference missing from the snapshot raises the `UY093` warning (misspelled
parent advancement, enchantment or attribute id), and the hint says to start the
server once to refresh `universe.json`.

## When to refresh

- after installing/removing mods, changing datapacks or switching game versions,
  start the server once;
- localized display names still come from `names.<locale>.json`, not from this
  file;
- textures, models and sound keys are client assets and are exported separately.

## Why one file

The editor only has to watch one mtime and parse once to serve completion,
reference checking and loot analysis; no per-registry file and no per-registry
loader.

## Client snapshot (client.json)

A client launch additionally writes `config/uniyaml/client.json`:

- `textures`: texture ids such as `minecraft:item/stone`;
- `models`: model ids such as `minecraft:item/generated`;
- `sounds`: sound ids.

Completion for `texture:` / `model:` / `sound:` uses it and reports `UY096` when
an asset does not exist. The file only exists after a client launch; server
setups skip those checks.
