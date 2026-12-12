# Language server capabilities

The UniYAML LSP is a separate Java process (`com.uniyaml.lsp.LspMain`, shipped inside
the mod jar); the VS Code extension only bridges JSON-RPC.

## Capability list

| Capability | Notes |
| --- | --- |
| Diagnostics | the UY family, with exact line/column and Quick Fixes |
| Completion | dispatched by path: directives / types / fields / items / tags / fluids / events / actions / tag kinds and members / loot tables / client assets |

### Completion context model (same as mature LSPs)

Completion is not "regexp the current line" but **position -> AST node -> ancestor key
path -> slot**:

```
CompletionContext.resolve(doc, line, ch)
  -> Ctx(path=["on","*","do","give","item"], slot=VALUE, key="item",
         directive="on", flow=false, parsed=false)
```

- when the document parses, the `YamlReader` AST (`keySpan` / value spans / sequence
  items) is walked level by level;
- half-written invalid YAML (`type: minecraft:`, `{item: `) makes the AST fail as a
  whole, so the ancestor path is **rebuilt from indentation** while keeping the
  directive and slot; this is the equivalent of a mature LSP's tolerant parse;
- keys may contain colons (`c:ingots:`, `uniyaml:a:`) and flow lines may hold two keys
  (`give: {item: `);
- dispatch is by **path shape**, not fixed indices, so block vs flow and one level more
  or less both work.

| Context | What is offered |
| --- | --- |
| top-level keys | directives (already written ones filtered out) |
| under `recipes:` | recipe ids / a fillable template |
| `recipes/<id>/type` value | recipe types (23 built-in plus contracts) |
| keys under `recipes/<id>` | fields of that type |
| `datapack:` | raw JSON: only path keys and references (items/enchantments/loot tables), **no recipe semantics** |
| `on:` | binding key -> event name -> action name -> action fields -> field values (`give.item` items, `set_block.block` blocks) |
| `on: ... when:` | expressions from the current event's properties (`player.` / `event.` / `level.`) |
| `tags:` | kind -> existing tag ids -> `add`/`replace` -> members (`#` switches to tags) |
| `loot:` | target table -> entry fields -> drop fields / items / tags |
| `recipes_patch:` / `recipe_remove:` | match filters (type/id/output/input/mod) -> from/to items |
| `items:` / `blocks:` | 15 item fields / 12 block fields plus enums (rarity/tool/tier, sound/block_type/model_type) |
| `advancement:` | 12 fields, icon->item, frame->task/goal/challenge, parent->exported advancements |
| `worldgen:` | ore -> 8 ore fields, block->blocks, biomes->biomes |
| `assert:` | 4 fixed predicates plus arguments (item / language / bool) |
| `generate:` | for_each(items/tag) -> as -> payload directive |
| `topology:` / `debug:` | fields come from `Directive.fields`; enums follow the field |

Regression guard: [tools/lsp-context-probe.js](../tools/lsp-context-probe.js) covers the
contexts above with 27 positions and 27 assertions; run it before changing completion.
The old line/indent heuristic still exists, but only as a fallback when the path cannot
be recognised.

| Feature | Notes |
| --- | --- |
| Hover | directives, fields, type descriptions |
| Go to definition | an id declared in scripts jumps back to the declaration |
| Semantic highlighting | YAML AST based: keys, string ids, numbers, `type` values |
| Code Action | spelling fixes, required fields, self-cycle removal, ... |
| Document Symbol | outline: directives -> entries -> fields |
| Folding Range | folds on YAML nodes |
| Document Highlight | same id / same key |
| References | finds the same id under `config/uniyaml/scripts` |
| Rename | only non-`minecraft:` namespaces, so vanilla references are never broken |
| Include/Var completion | `${` / `{{` offer variables; `!include` / `extends:` offer file paths |
| Include/Var hover | variable values, resolved absolute include paths |
| Include/Var definition | jumps to the `vars:` declaration; includes jump to the target file |
| Document Link | include / extends paths are clickable (including `key: !include`) |
| Workspace Symbol | search recipes/items/advancements across scripts, prefix matches first |
| Workspace id navigation | recipe/item/block/advancement/loot table/tag ids jump to their declaration |
| Workspace diagnostics | scans `config/uniyaml/scripts` at startup, reports even for unopened files, refreshes on save; the `workspace/diagnostic` pull covers open documents plus the scripts on disk |
| UY113 Quick Fix | adds the variable definition to `vars:` |
| Inlay Hint | `${VAR}` shows the value; `!include`/`extends` shows the resolved file name or "missing" |
| Code Lens | "show recipe JSON" on recipes; "copy id" on items/blocks/advancements/loot/tags |
| Selection Range | word -> line -> same-indent block -> whole document |
| Semantic references | id declaration plus uses; comment lines skipped |
| Prepare Rename | validates the id and range before showing the rename box; `#tag` must keep its `#` |
| Include outline | outline shows `!include` / `extends` entries |
| Comment folding | consecutive `#` comment blocks fold separately |
| Formatting | indentation normalised to 2 spaces; block scalars follow the outer level; inline comments preceded by two spaces; flow not reordered; long lines not force-wrapped |
| Range formatting | only the selected lines are rewritten; indent is still derived from the whole file, so a selection formats the same way a full format would |
| On-type formatting | after Enter the new line is indented from the previous one (`key:` opens two spaces, everything else keeps the parent indent) |
| Semantic token range | the editor asks for the visible range only instead of re-sending the whole document |
| Include follow on rename | renaming a script file rewrites the `!include` / `extends` lines in other scripts that pointed at it |
| Rename conflicts | refuses to rename when the target id already exists |
| Pull Diagnostics | server-side full report; the client pulls on save and writes into the diagnostic collection |
| Variable rename | renames `${VAR}` / `{{ VAR }}` together with the `vars:` declaration |

## References

Navigation and refactoring follow the Minecraft datapack IntelliSense ideas of
[Spyglass](https://github.com/SpyglassMC/Spyglass) (live diagnostics, completion,
semantic colouring, navigation, refactoring) and the earlier
[datapack-language-server](https://github.com/SPGoding/datapack-language-server).

Their datapack-directory assumptions are not copied: a UniYAML script is a single YAML
DSL, so symbols, folding and references work directly on the `YamlNode` tree and the
`config/uniyaml/scripts` directory.

## Locating Java

Before starting the LSP the extension looks for Java in this order:

1. the `uniyaml.javaPath` setting;
2. `JAVA_HOME/bin/java`;
3. the process `PATH` / `where java`;
4. common JDK install directories;
5. a shallow drive-root scan (e.g. `E:\jdk-21\...`).

If nothing is found it opens a file picker and writes the chosen path back to the
setting. This makes VS Code started from a desktop icon (without PATH/JAVA_HOME) work.

## Item icon QuickPick

VS Code's `CompletionItem` has no image field; to get ProbeJS-style inline icons the
extension uses the native QuickPick:

- on client start it exports local item/block textures to
  `config/uniyaml/icons/<ns>/<item|block>/<path>.png`;
- the command `uniyaml.pickItem` (`Ctrl+Alt+I`) opens a native QuickPick;
- each entry has an `iconPath`, the localized name and the id, with typed filtering;
- the selection is inserted at the cursor or replaces the selection;
- textures are written locally only and are never shipped with the jar.

This is not an LSP completion list, but it is native VS Code UI with no extra client.

## Inline item icons in the editor

`uniyaml.inlineItemIcons` (default `true`) draws a 16x16 local texture in front of item and
block ids in YAML fields:

```yaml
- item: [icon] minecraft:cobblestone
- id:   [icon] minecraft:gravel
```

- ranges come from `uniyaml/itemIcons` (AST/regex scan plus registry validation);
- icons come from `config/uniyaml/icons`;
- the client only writes local textures, nothing ships with the jar;
- turn the setting off to get plain text back.

## Recipe info hint

Recipe keys get a light-weight hint that never competes with diagnostics:

- a blue Information squiggle (`UY200`);
- the message shows only type, display name and field count:
  ```
  `create:crushing` - Create crushing - 4 fields
  ```
- the hover card adds:
  - the field list;
  - required fields;
  - the first baseline recipe as an example.

Design rules:

- the whole contract is never repeated in the message;
- impact analysis is not mixed into this hint;
- blue means Information, not warning or error;
- disabling `diagnostics` does not affect hover.

## Patch directives

`items_patch`, `blocks_patch` and `entity_attributes` are scalar-map directives:
first level completes the target id (item / block), the second level completes the fields, and
`blocks_patch.sound` completes the sound names. The JSON Schema is regenerated whenever it is
missing or stale, so new directives reach the editor without deleting the file.
