# Special recipes: writing datapacks more briefly

Recipes such as Create sequenced assembly, Nature's Aura tree ritual or Industrial
Foregoing dissolution chamber are, at heart, **datapack JSON**. YAML can already hold
that JSON verbatim, but field names, object wrapping and string escaping scare
newcomers away. This layer does **expansion**, not a new format: short YAML compiles to
standard datapack JSON, and the game sees the vanilla-format document.

## 1. Create sequenced assembly: `assembly:`

```yaml
recipes:
  uniyaml:precision_mechanism_from_gold:
    assembly:
      input: minecraft:gold_ingot
      transitional: create:incomplete_precision_mechanism
      loops: 2
      results:
        - {item: create:precision_mechanism, chance: 1.0}
        - {item: minecraft:gold_nugget, chance: 0.5}
      steps:
        - deploying: {with: create:cogwheel}
        - filling: {fluid: minecraft:water, amount: 250}
        - pressing: {}
```

Compiles to:

```json
{
  "type": "create:sequenced_assembly",
  "ingredient": {"item": "minecraft:gold_ingot"},
  "transitional_item": {"id": "create:incomplete_precision_mechanism"},
  "loops": 2,
  "sequence": [
    {"type": "create:deploying",
     "ingredients": [{"item": "create:incomplete_precision_mechanism"}, {"item": "create:cogwheel"}],
     "results": [{"id": "create:incomplete_precision_mechanism"}]},
    {"type": "create:filling",
     "ingredients": [{"item": "create:incomplete_precision_mechanism"},
                     {"type": "neoforge:single", "fluid": "minecraft:water", "amount": 250}],
     "results": [{"id": "create:incomplete_precision_mechanism"}]},
    {"type": "create:pressing",
     "ingredients": [{"item": "create:incomplete_precision_mechanism"}],
     "results": [{"id": "create:incomplete_precision_mechanism"}]}
  ],
  "results": [{"id": "create:precision_mechanism", "chance": 1.0},
              {"id": "minecraft:gold_nugget", "chance": 0.5}]
}
```

Rules:

- `transitional` becomes the first ingredient and the output of every step;
- each `steps` entry is a single-key mapping whose key is the step type (`deploying`,
  `filling`, `pressing`, `emptying`, `spouting`, `cutting`, `milling`, ...); the
  `create:` prefix is added automatically;
- `deploying` takes `with: item` (also accepts `item:`, `tag:` or a list);
- `filling` / `emptying` / `spouting` take `fluid:` plus an optional `amount:`
  (default 1000) and are wrapped into NeoForge's single-fluid element;
- `loops` defaults to 1; when `results` is omitted the recipe produces the item named
  by the recipe id.

## 2. Any modded recipe: ingredient and result shorthand

For types with **no built-in schema** (`create:*`, `naturesaura:*`,
`industrialforegoing:*`, ...), datapack fields may use shorthand:

| Shorthand | Expands to |
| --- | --- |
| `minecraft:stone` (inside `ingredients` / `input` lists) | `{item: minecraft:stone}` |
| `"#minecraft:planks"` | `{tag: minecraft:planks}` |
| `{fluid: minecraft:water, amount: 1000}` | `{type: neoforge:single, fluid: ..., amount: ...}` |
| `output: minecraft:diamond` | `output: {item: minecraft:diamond}` |
| `sapling: minecraft:oak_sapling` | `sapling: {item: ...}` |
| `results: [minecraft:stick]` | `results: [{id: minecraft:stick}]` |

### Nature's Aura tree ritual

```yaml
recipes:
  naturesaura:tree_ritual/nature_altar:
    type: naturesaura:tree_ritual
    ingredients:
      - create:creative_blaze_cake
      - create:precision_mechanism
      - naturesaura:token_joy
      - "#minecraft:planks"          # a tag
    sapling: minecraft:oak_sapling
    output: {item: naturesaura:nature_altar, count: 1}
    time: 100
```

### Industrial Foregoing dissolution chamber

```yaml
recipes:
  industrialforegoing:dissolution_chamber/steel_casing:
    type: industrialforegoing:dissolution_chamber
    input:
      - powah:steel_energized
      - industrialforegoing:machine_frame_supreme
      - "#c:plates"
    inputFluid: '{FluidName:"industrialforegoing:ether_gas",Amount:100}'
    processingTime: 100
    output: {item: mekanism:steel_casing}
    outputFluid: ''
```

Fields such as `inputFluid` that embed an NBT string get no magic inference: write the
string as is and wrap it in single quotes. **When you are unsure about a field name,
`datapack:` with the raw JSON is still the safest option.**

## 4. Templates for any mod: generated from contracts

Contracts (`config/uniyaml/contracts/auto-*.json`) already record the field names,
shapes, required flags and element keys of every recipe type, so templates can be
**generated**, not hand-written per mod:

```powershell
.\tools\lint.ps1 --recipe-templates config\uniyaml\templates
```

This writes about 40 files, grouped as `type -> file` (based on the installed mods):

```
templates/
├── index.md
├── create/
│   ├── crushing.yaml
│   ├── filling.yaml
│   └── ...
└── minecraft/
    ├── crafting_shaped.yaml
    └── ...
```

Each file is a recipe skeleton that **passes validation**; copy it into `scripts/` and
edit the values:

```yaml
# generated: create:filling
# contract fields: results, ingredients
recipes:
  uniyaml:template_create_filling:
    type: create:filling
    results:
      - id: minecraft:stone
    ingredients:
      - item: minecraft:stone
```

The editor equivalent: after writing `type: <any modded type>`, completion on the next
line offers "Complete fields (<type>, from contract)"; selecting it fills in every field
and array element key from the contract, with Tab to move through the values.

Templates are not hardcoded prose: every entry is assembled from **local data**:

- fields and required flags come from contracts (or the built-in schema descriptions);
- "Example: `create:filling/chocolate_glazed_berries` -> ..." comes from a real recipe of
  that type in `config/uniyaml/recipes.json`;
- the YAML preview in the documentation is exactly what gets inserted (minus snippet
  placeholders).

So the templates and examples match what you have installed; without a mod or before the
server has run, the documentation explicitly says "Example: none (generated after the
server starts)" instead of inventing one.

This requires contracts: install the mods, start the server once, and keep `probe.txt` at
`auto` (the default). Without contracts the fallback is a skeleton of required field
names only.

## 5. Boundaries

- shorthand applies to **unknown types only**; the 23 vanilla types still use the
  built-in schema (`pattern` / `key` / `result`, ...).
- when contracts exist (`contracts/auto-*.json`), field names are still validated
  (UY038); shorthand does not change whether a field exists.
- `assembly` is dedicated syntax and cannot be mixed with `type` or other fields.
- every output is standard JSON and identical across loaders; the `neoforge:single`
  fluid element is NeoForge format, so Fabric needs the loader's equivalent (use
  `datapack:` as the fallback).
