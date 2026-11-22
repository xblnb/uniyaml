# Safe edit

Deleting a recipe is still an edit, so it goes through "safe edit" instead of a
separate delete command.

## How to start it

- recipe CodeLens: `Safe edit…`
- command palette: `UniYAML: Safe Edit (check unsaved changes)`
- keybinding: `Ctrl+Alt+Shift+M`

Flow:

1. read the file's last saved text;
2. compare it with the current unsaved text;
3. the server's `uniyaml/modifyImpact` computes
   - `lostSources`: items that lose their only recipe source,
   - `gainedSources`: items that gain a source;
4. the safe edit panel opens;
5. `Apply changes` saves the document, `Cancel` leaves the file alone, `View diff`
   opens a diff.

## Panel text

```text
! Safe edit

After the change, 1 item loses its only recipe source.
Scope: recipe layer, 14656 baseline recipes

Lose their only recipe source (1)
! uniyaml:old_dust    Before: uniyaml:m1

New sources (1)
✓ uniyaml:new_dust    Added: uniyaml:m1

Recipe-layer sources only; loot, trading and worldgen are not analysed.

[View diff] [Cancel] [Apply changes]
```

## Boundaries

- only the recipe layer is analysed today;
- it previews the **unsaved** change, so run it before saving;
- to delete a recipe, delete the block first and then press `Ctrl+Alt+Shift+M`;
  `lostSources` lists the affected items;
- it never edits `topology.allowed_orphans` for you;
- with no unsaved change it only shows a status message and does not open the panel.

## Protocol

```json
{
  "method": "uniyaml/modifyImpact",
  "params": {
    "textDocument": { "uri": "file:///..." },
    "originalText": "..."
  }
}
```

Response:

```json
{
  "kind": "modification",
  "lostSources": [{ "item": "uniyaml:old_dust", "before": ["uniyaml:m1"] }],
  "gainedSources": [{ "item": "uniyaml:new_dust", "after": ["uniyaml:m1"] }],
  "counts": { "lost": 1, "gained": 1 },
  "analysisScope": "recipe layer"
}
```
