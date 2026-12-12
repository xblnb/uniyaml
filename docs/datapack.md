# Raw datapacks: path shorthand, validation, completion and highlighting

The `datapack:` directive writes arbitrary datapack JSON from YAML. YAML is a
superset of JSON, so vanilla JSON can be pasted as-is; anchors, `<<` merge keys
and comments also work.

## 1. Path shorthand

```yaml
datapack:
  namespace: mymod                 # optional, defaults to uniyaml
  advancement/root:                # data/mymod/advancement/root.json
    display: {title: Ruby, icon: {id: mymod:ruby}}
    criteria:
      has_ruby:
        trigger: minecraft:inventory_changed

  loot_table/blocks/ruby_ore:      # data/mymod/loot_table/blocks/ruby_ore.json
    pools:
      - rolls: 1
        entries:
          - {type: minecraft:item, name: mymod:ruby}

  tags/item/ruby:                  # data/mymod/tags/item/ruby.json
    values: [mymod:ruby, minecraft:diamond]
```

You can also write the full path `data/mymod/...json`, or prefix another
namespace: `othermod:advancement/x`. Known directories live in
`DatapackSchema.DIRECTORIES` (advancement, loot_table, recipe, tags/*, predicate,
item_modifier, function, worldgen/*, dimension, damage_type, enchantment, ...).

## 2. Validation (local)

| Code | Severity | What |
| --- | --- | --- |
| `UY025` | error | invalid path (the hint lists usable directories) |
| `UY026` | error | unsupported value type (e.g. a YAML date) |
| `UY027` | error | malformed merge key |
| `UY090` | error / warning | JSON shape does not match the directory |
| `UY092` | warning | an item/block/fluid in a tag is missing from the snapshot |

Shape checks currently performed:

- `advancement`: non-empty `criteria`, each criterion with a string `trigger`;
- `loot_table`: non-empty `pools`, each pool with `entries`, each entry with `type`;
- `tags/*`: an array `values`; `tags/item|block|fluid` are checked against
  `registry.json`;
- `item_modifier`: must have `function`;
- `recipe`: must have `type`;
- `predicate`: must be an object.

Unknown directories are never guessed: the shorthand only accepts known
directories, while a full `data/...` path is passed through untouched (a door for
mod-defined registries).

## 3. Completion

- Under `datapack:`: every directory shorthand (`advancement/`, `loot_table/`, ...)
  plus `namespace:`;
- inside a directory: common fields (`criteria`, `display`, `pools`, `values`,
  `replace`, ...);
- `name:` / `item:` / `id:` / `icon:` and the `values` list of `tags/*`: item,
  block and fluid ids (display name, pinyin and `#tag` all work).

## 4. Syntax highlighting

The LSP provides semantic highlighting (`textDocument/semanticTokens/full`) on top
of the active theme:

- namespaced ids (`minecraft:glass`, `create:chocolate`) -> `namespace`
- tags (`#minecraft:planks`) -> `namespace`
- keys -> `property`
- numbers -> `number`
- the type id after `type:` -> `keyword`

Structural highlighting still comes from VS Code's YAML grammar; semantic tokens
only add the value layer.

## 5. Mod-owned data (aw:)

Vanilla directories are whitelisted and schema-checked. Data formats owned by other mods are
unknown to that schema, so they go through `raw:`: keys are datapack paths (with or without the
leading `data/`), the directory whitelist is skipped, and the path shape is still validated.

``yaml
datapack:
  raw:
    # data/curios/curios/slots/ring2.json
    curios/curios/slots/ring2:
      order: 100
      size: 1
      icon: minecraft:textures/item/gold_ingot.png

tags:
  item:
    curios:ring2:            # Curios maps items to slots with item tags
      add: [minecraft:diamond]
``

That is how trinket, spell and radial inventories are edited: their slot definitions are datapack
JSON, and their item/slot mapping is usually a tag. What stays out of reach is the UI (rendered by
the mod), the contents of a slot (player NBT) and any mod that hard-codes its slots in Java.

``text
examples/scripts/integrations.yaml
``