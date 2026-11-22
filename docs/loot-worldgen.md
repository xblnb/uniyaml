# Loot tables and worldgen: the boundaries of two directives

Both directives solve the same problem: **vanilla JSON is deep, but the common 80%
needs a few lines of YAML**. Their shared principle: shorthand covers the common case,
`table:` / full providers cover the rest, and neither locks you in.

## `loot:` loot tables

### Keys and paths

| Key | Generated path |
| --- | --- |
| `uniyaml:ruby_ore` (no `/`) | `data/uniyaml/loot_table/blocks/ruby_ore.json` |
| `uniyaml:chests/cache` (with `/`) | `data/uniyaml/loot_table/chests/cache.json` |

That rule makes "block drops" effortless while still allowing any vanilla table to be
overridden (`minecraft:blocks/stone`, `minecraft:chests/simple_dungeon`). The namespace
must exist: vanilla tables use `minecraft:`.

### Two mutually exclusive forms

```yaml
loot:
  uniyaml:ruby_ore:
    drops:                       # shorthand: each entry is its own pool (rolls = 1)
      - item: uniyaml:ruby
        count: 1..3
        fortune: true
        no_silk_touch: true
      - item: uniyaml:ruby_ore
        silk_touch_only: true
    type: minecraft:block        # optional, defaults to block
    random_sequence: uniyaml:ruby_ore   # optional, defaults to the table id

  uniyaml:chests/cache:
    table:                       # full table: passed through (YAML, anchors allowed)
      type: minecraft:chest
      pools: []
```

### Drop fields

| Field | Type | Meaning |
| --- | --- | --- |
| `item` / `tag` | id | one of the two; `tag` entries default to `expand: false` (pick one from the tag) |
| `count` | integer / `"1..3"` / `{min,max}` / `{type: ...}` | generates `set_count`; a range generates `minecraft:uniform` |
| `chance` | 0–1 | generates a `minecraft:random_chance` condition |
| `weight` | >=1 | only matters with several entries in one pool (`drops` gives each its own pool) |
| `fortune` | bool | `apply_bonus` + `uniform_bonus_count` |
| `smelt` | bool | `furnace_smelt` (auto-smelting) |
| `silk_touch_only` | bool | silk touch only: `match_tool` + an `enchantments` predicate |
| `no_silk_touch` | bool | non-silk-touch only: wrapped in `inverted` |
| `explosion_decay` | bool | defaults to true for `block` tables |
| `expand` | bool | `tag` entries only: expand into one entry per item |

**Why each `drops` entry is its own pool**: "drop A and drop B" becomes the natural
way to write it, with no need to understand alternatives. To pick one of several, write
a weighted pool with `table:`; that split is deliberate, so two semantics never mix in
one shorthand.

### Phase

Data phase. After `/uniyaml reload` vanilla's `ReloadableServerRegistries` re-parses and
validates; mistakes show up in the log as
`Found loot table element validation problem in <id>`.

## `worldgen:` ore generation

### Timing: why a restart is required

| Phase | What happens |
| --- | --- |
| mod construction | scripts compile; `worldgen` files enter the virtual datapack (this mod does it **early**) |
| `WorldLoader.load` (before the server object) | vanilla reads `worldgen/configured_feature`, `placed_feature`, `biome_modifier` |
| `ServerStartedEvent` | this mod runs its normal full reload (items/recipes/loot) |
| `/reload` | vanilla re-reads only `RegistryLayer.RELOADABLE` (loot tables included), **never worldgen** |

Therefore:

- editing `worldgen` requires a restart; `/uniyaml reload` reports `UY064`;
- a restart only affects **chunks that do not exist yet**;
- after startup one registry line is printed:
  `worldgen loaded configured_feature 1/1, placed_feature 1/1`;
- a broken file only produces `Couldn't parse element` in the startup log and the feature
  silently disappears; that count line exists to catch it.

### Fields

```yaml
worldgen:
  uniyaml:ruby_ore:          # the id cannot contain `/` (it names three files)
    ore:
      block: uniyaml:ruby_ore         # required: the ore block
      size: 9                         # vein size 1–64, default 9
      count: 4                        # attempts per chunk 1–64, default 2
      height: {min: -16, max: 48}     # required: absolute Y, uniform
      targets:                        # optional: defaults to stone + deepslate tags
        - stone_ore_replaceables
        - {tag: deepslate_ore_replaceables, block: uniyaml:deepslate_ruby_ore}
      biomes: "#minecraft:is_overworld"   # optional: string / list / false
      step: underground_ores              # optional: Decoration enum name
      discard_chance_on_air_exposure: 0.0 # optional
```

- strings in `targets` get the `minecraft:` prefix; a `{tag, block}` mapping gives the
  deepslate variant its own block;
- `height: {min,max}` generates `minecraft:uniform`; a mapping with `type` (e.g.
  `{type: minecraft:trapezoid, min_inclusive: {above_bottom: -64}, ...}`) is passed
  through as written;
- `biomes: false` generates only configured/placed and no biome modifier (wire it
  yourself with `datapack:`).

### Loader difference (important)

`neoforge:add_features` inside `biome_modifier` is a **NeoForge** registry; Fabric does
not read it. On Fabric:

- the feature is generated and registered normally;
- but it is never added to a biome, so **the ore will not generate**;
- the startup log warns about this instead of failing silently.

To make it work on Fabric, set `biomes: false` and add the placed_feature to biomes with
Fabric means (code or your own datapack setup).

## Error codes

| Code | Meaning |
| --- | --- |
| `UY064` | worldgen definition differs from startup; restart required |
| `UY070` | invalid loot table id |
| `UY071` | `drops` / `table` shape wrong (mixed, missing, wrong type) |
| `UY072` | a drop gives neither `item` nor `tag`, or both |
| `UY073` | invalid `count` form or range |
| `UY074` | invalid `chance` / `weight` / boolean option |
| `UY080` | invalid worldgen id |
| `UY081` | missing `ore` or the structure is not a mapping |
| `UY082` | invalid `block` / `size` / `count` / `targets` / discard |
| `UY083` | missing `height` or invalid range |
| `UY084` | invalid `biomes` / `step` |

## Self-check

```powershell
.\tools\lint.ps1 --loot-check
.\tools\lint.ps1 --worldgen-check
```

## Appending to an existing loot table (NeoForge GLM)

```yaml
loot:
  modify:
    minecraft:blocks/stone:
      drops:
        - item: minecraft:diamond
          chance: 0.1
          conditions:
            - tool: "#minecraft:pickaxes"
```

This generates three files:

- `data/uniyaml/loot_table/modify/<slug>.json`: the sub-table to append;
- `data/uniyaml/loot_modifiers/<slug>.json`: the `neoforge:add_table` modifier;
- `data/neoforge/loot_modifiers/global_loot_modifiers.json`: registers the modifier
  globally.

Conditions use `neoforge:loot_table_id` to match the target table; that is a NeoForge
capability, and Fabric needs its own global modifier implementation.

## Changing the structure of an existing table (remove / replace / rolls)

```yaml
loot:
  modify:
    minecraft:blocks/stone:
      remove:
        - minecraft:cobblestone
      replace:
        minecraft:flint: minecraft:emerald
      rolls: 2
      drops:
        - item: minecraft:diamond
```

- requires one server start to produce `universe.json` (which holds the original tables);
- `remove` deletes entries (supports `#tag`), `replace` swaps an entry id, `rolls` changes
  the rolls of every pool;
- the output is a full replacement table at the same path, not a GLM append;
- if nothing matched, a `UY095` warning is reported.
