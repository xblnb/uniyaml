# UniYAML LSP feature audit (compared with ProbeJS)

> Audited 2026-11-21. Conclusions rest on this repository's code, the capabilities that
> `initialize` actually returns, the providers the client registers, and hands-on VS Code
> testing. ProbeJS is judged from its public README/docs and from what stable VS Code APIs
> allow.

## 1. Counting method

### Server `initialize` capabilities

Actually returned:

| Capability | Status |
| --- | --- |
| `textDocumentSync` | full sync |
| `completionProvider` | yes, trigger characters `space : $ { / .`, `resolveProvider` |
| `hoverProvider` | yes |
| `definitionProvider` | yes |
| `documentSymbolProvider` | yes |
| `foldingRangeProvider` | yes |
| `documentHighlightProvider` | yes |
| `referencesProvider` | yes |
| `renameProvider` | yes, including `prepareProvider` |
| `codeActionProvider` | yes, `resolveProvider` |
| `documentLinkProvider` | yes |
| `workspaceSymbolProvider` | yes |
| `semanticTokensProvider` | yes, `full` and `range` |
| `inlayHintProvider` | yes, `resolveProvider` |
| `documentFormattingProvider` | yes |
| `documentRangeFormattingProvider` | yes |
| `documentOnTypeFormattingProvider` | yes, trigger `\n` |
| `codeLensProvider` | yes |
| `selectionRangeProvider` | yes |
| `diagnosticProvider` | yes, full report, `workspaceDiagnostics: true` |
| `workspace` | yes, `fileOperations.willRename` for `**/*.{yaml,yml}` |

21 capability keys in total (18 before the P1 round in section 4). The three lazy entry
points (`completionItem/resolve`, `codeAction/resolve`, `inlayHint/resolve`) are advertised
as `resolveProvider` flags on the capabilities above rather than as separate keys; all three
answer with the item they were given, because every item is complete when it is sent.

### VS Code providers registered by the client

18 in total:

- Completion
- Hover
- Definition
- DocumentSymbol
- FoldingRange
- DocumentHighlight
- Reference
- Rename (including prepare)
- DocumentLink
- WorkspaceSymbol
- InlayHints
- DocumentFormatting
- RangeFormatting
- OnTypeFormatting (Enter)
- CodeLens
- SelectionRange
- SemanticTokens (full and range)
- CodeActions

Plus:

- a diagnostic collection: server push plus pull on save;
- a status bar item;
- a QuickPick item picker;
- inline item/block icons;
- an `onDidRenameFiles` handler that applies the server's include fix-up;
- commands such as `showRecipeJson`, `replaceWithExample`, `triggerSuggest`, `pickItem`.

### Rules and diagnostic surface

- unique diagnostic codes: **80** (the used subset of `UY001`–`UY116`);
- automatic Quick Fixes: **11 kinds** (UY025/113/090/092/040/003/024/006/026/038/008/004);
- completion data sources: **19 builders**, covering directives, templates, types,
  fields, items, blocks, fluids, tags, pinyin, universe, assets, loot tables, datapack,
  includes and variables.

## 2. What the LSP already does

### 2.1 Editing support

| Feature | Behaviour |
| --- | --- |
| Completion | directives, recipe templates, types, fields, items/blocks/fluids, tags, datapack paths, loot tables, include files, variables |
| Localized/pinyin completion | display name, full pinyin, initials; display names rank first |
| Hover | directives, fields, types, contracts, variables, includes, declared ids, localized item names, tag members, recipe produce/use |
| Go to definition | templates, variables, includes, declared ids, with a workspace index fallback |
| References/rename | ids and variables; comments skipped; cross-file; pre-rename validation |
| Document symbols | hierarchical DocumentSymbol, switchable to a flat outline that expands includes |
| Folding | nodes and consecutive comment blocks |
| Highlight | every occurrence of the current id |
| Semantic tokens | AST-driven namespace/property/number/keyword |
| Inlay hints | `${VAR}` values; include/extends target file name or "missing" |
| Formatting | 2-space indent, block scalar indent, two spaces before inline comments, flow not reordered |
| Range formatting | the selected lines only, with the same indent rules a full format would apply |
| On-type formatting | after Enter the new line takes the previous line's indent; `key:` opens two more spaces |
| CodeLens | show recipe JSON; copy id for items/blocks/advancements/loot/tags; loot.modify target table |
| Selection range | word -> line -> same-indent block -> document |
| Document link | `!include` / `extends` paths are clickable, including `key: !include` |
| Code action | 11 deterministic Quick Fixes across 80 diagnostics; UY110 creates the include file; UY028 renames a declaration |
| Diagnostics | syntax, directives, fields, types, ids, tags, includes, variables, contracts, universe, datapack, loot, ... |
| Pull diagnostics | `textDocument/diagnostic` full report; the client pulls on save |
| Workspace pull diagnostics | `workspace/diagnostic` reports open documents plus the scripts on disk |
| Rename follow-up | renaming a script rewrites the `!include` / `extends` lines of the files that used it |
| Safe edit | recipe CodeLens / `Ctrl+Alt+Shift+M`; diffs against the last save, previews lost/gained sources, saves on confirm |
| Inline icons | local 16x16 textures in front of item/block ids |
| QuickPick | `Ctrl+Alt+I` with icons, localized names and id filtering |

### 2.2 UniYAML-specific

- `!include` recursion, `extends` deep merge, `vars` scoping, `${VAR}` /
  `{{ VAR | default() }}` interpolation;
- a contract library (`contracts/auto-*.json`) driving modded recipe field completion and
  validation;
- offline snapshots: `registry.json` / `recipes.json` / `names.*.json` / `universe.json` /
  `client.json`;
- universe references, asset references, datapack paths, loot table edits;
- generated recipe JSON preview plus "replace with this example";
- a missing asset is reported instead of silently passing.

## 3. Compared with ProbeJS

### 3.1 What ProbeJS is

Its public README says:

> A data dumper and typing generator for the KubeJS functions, constants and classes.

It generates TypeScript declarations; completion, navigation and type checking are done
by **VS Code's TypeScript language service**, and the extension keeps a connection to a
running Minecraft instance. It is not a YAML LSP.

### 3.2 Feature matrix

| Dimension | UniYAML | ProbeJS | Verdict |
| --- | --- | --- | --- |
| Target language | YAML DSL | KubeJS JavaScript/TypeScript | different tracks |
| Item/block id completion | yes, localized/pinyin | yes, TypeScript literals | tie (different strengths) |
| Tag/fluid completion | yes | yes | tie |
| Recipe type/field completion | yes, contract-driven | through generated TS types | tie |
| Java class/method/event completion | **none** | yes, ProbeJS core | **not met** |
| JS/TS type checking | **none** | yes, TS language service | **not met** |
| YAML syntax/semantic diagnostics | yes, 80 UY codes | not applicable | **beyond** |
| YAML Quick Fix | yes, 11 kinds | not applicable | **beyond** |
| YAML formatting | yes | not applicable | **beyond** |
| include/extends/variables | yes | no (TS modules differ) | **beyond** |
| Recipe JSON preview | yes | limited/needs extra tooling | **leading** |
| Document symbols/folding | yes | TS provides JS symbols | tie |
| References/rename | yes, ids/variables | TS provides it | tie |
| Semantic tokens | yes, YAML AST | TS provides JS | tie |
| Inline icons | yes, local textures | not confirmed from public source | undetermined |
| Icons inside the completion list | **not possible** (VS Code stable API) | non-standard if present | equally limited |
| Offline work | yes, snapshot-driven | needs dump/connection | **leading** |
| Live game connection | no, snapshots | yes | **not met** |
| Multi-language/multi-root workspaces | basic support | depends on TS workspaces | unverified |

### 3.3 Conclusion

**If "good enough" means "a mature Minecraft YAML DSL IDE": yes, basically.**

- editing, navigation, diagnostics, fixes, formatting, includes, templates, icons and
  offline snapshots all form closed loops;
- it is clearly stronger than ProbeJS on YAML validation and Quick Fixes (ProbeJS does
  no YAML at all).

**If "good enough" means "covers ProbeJS's KubeJS JS development experience": no.**

- no Java class/method/event completion;
- no JS/TS type checking, signature help, call hierarchy or type hierarchy;
- no live game connection;
- none of that can be added by extending a YAML LSP; it needs a separate TS/JS language
  service or a type-declaration generator.

## 4. Remaining generic LSP gaps

By priority:

1. **P0: false positives for included fragments (already fixed).**
   `lsp_ingredients.yaml` is a list fragment pulled in by `!include`; opening it directly
   used to report `UY007 root node must be a mapping`. Both push and pull diagnostics now
   recognise an included fragment and skip UY007; `textDocument/diagnostic` returns an
   empty array in that case.

2. **P1: generic LSP completeness (implemented).**
   - `textDocument/rangeFormatting` - the selection is reindented, the rest of the file is
     untouched;
   - `textDocument/onTypeFormatting` - Enter indents the new line from the previous one;
   - `completionItem/resolve`, `codeAction/resolve`, `inlayHint/resolve` - pass-throughs,
     because every item is already complete when it is sent;
   - `semanticTokens/range` - the editor's viewport request;
   - `workspace/diagnostic` - open documents plus the scripts on disk;
   - `workspace/willRenameFiles` - renaming a script rewrites the `!include` / `extends`
     lines that pointed at it;
   - regression guard: `tools/lsp-p1-check.ps1`, 18 assertions driven through the real
     server (capabilities, both formatting modes, token range, resolve, workspace
     diagnostics, rename fix-up).
   The client side is wired for the ones that are user-visible: range formatting,
   on-type formatting, range semantic tokens, and an `onDidRenameFiles` handler that
   applies the rename fix-up (VS Code's willRename event carries only the old URIs, so
   the request is sent right after the rename instead).

   Deliberately still absent, and not defects:
   - `textDocument/signatureHelp` - the DSL has no call syntax;
   - `textDocument/typeDefinition` / `implementation` - there are no types to jump to.

3. **P2: matching ProbeJS**
   - generate TypeScript declarations for the KubeJS/Java API;
   - or add a JS script mode to UniYAML backed by the TS language service;
   - connect to the game live instead of "export, then restart the editor".

4. **P3: engineering**
   - client UI automation tests;
   - multi-root workspaces, remote/container paths;
   - large-project performance baseline (currently p95 about 83 ms with a 50-mod
     snapshot; see the history).

## 5. Evidence

- server capabilities: what `LspMain.serverCapabilities()` returns from `initialize`;
- client providers: the 18 `vscode.languages.register*` calls in `vscode/extension.js`;
- diagnostic codes: 80 unique `UY` codes in the sources;
- Quick Fixes: the 11 `case` branches in `QuickFixer.java`;
- hands-on checks:
  - `five-minute.ps1` all green;
  - NeoForge/Fabric builds pass;
  - VS Code screenshots: CodeLens/Inlay, expanded outline, QuickPick icons, inline field
    icons.
- screenshots:
  - `docs/screenshots/lsp-code-lens-inlay.png`
  - `docs/screenshots/lsp-expanded-outline.png`
  - `docs/screenshots/lsp-quickpick-icons.png`
  - `docs/screenshots/lsp-inline-item-icons.png`

## 6. ProbeJS references

- [ProbeJS README](https://github.com/Prunoideae/ProbeJS/blob/1.21/README.md)
- [ProbeJS extension usage](https://github.com/Prunoideae/ProbeJS/blob/1.21/docs/extension-usage/page.md)
- [ProbeJS documentation](https://kubejs.com/wiki/addons/probejs)

> The exact implementation of ProbeJS's completion-list icons is not confirmed from its
> public source; this audit relies on its public description and on the stable VS Code API
> boundaries. Stable `CompletionItem` has no `iconPath`, so inline icons in the completion
> list cannot be a normal extension capability.
