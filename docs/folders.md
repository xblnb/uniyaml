# Where files go: directives decide the phase, folders only group

## In one sentence

There is **one script root** (`config/uniyaml/scripts/`); `startup/` and `server/`
subfolders are recommended, but **the phase comes from the directive, not the
folder** — so putting a file in the wrong folder cannot silently break it, at most
it adds a hint.

## Compared with KubeJS

| KubeJS | UniYAML | Note |
| --- | --- | --- |
| `kubejs/startup_scripts/` | `config/uniyaml/scripts/startup/` | registration-time directives such as `items:` / `blocks:` |
| `kubejs/server_scripts/` | `config/uniyaml/scripts/server/` | recipes, tags, patches, assertions; follows resource reloads |
| `kubejs/client_scripts/` | **none** | models and language are generated from content; client behaviour is not covered |

Recommended layout (folder names are a convention; scanning is recursive):

```
config/uniyaml/
├── scripts/
│   ├── startup/           # requires a restart: items, blocks
│   │   └── items.yaml
│   └── server/            # hot-reloadable: recipes, tags, recipes_patch, assert
│       ├── recipes.yaml
│       └── tags.yaml
├── contracts/             # contracts (generated + hand-written)
├── registry.json          # registry snapshot
├── recipes.json           # recipe snapshot
└── manifest.json          # generated-content manifest
```

## Why folders do not decide the phase

A KubeJS script is a **program**, so the loader cannot tell statically whether it
registers an item or rewrites a recipe; the folder has to carry that meaning. Our
scripts are **data**, so each directive's phase is known at compile time:

| Directive | Phase | Restart after editing? |
| --- | --- | --- |
| `items` / `blocks` | startup | yes |
| `worldgen` | startup | yes, and it only affects chunks not generated yet |
| `recipes` / `recipe_remove` / `recipes_patch` / `loot` | data | no |
| `tags` / `datapack` / `assert` / `topology` | data | no |
| `generate` | follows the directives it generates | depends on the output |
| `on` / `log` / `debug` | runtime | no |

Therefore:

- **a misplaced file still works**: `items:` under `server/` is still registered at
  startup (folders carry no semantics);
- **mixing phases in one file warns**: `UY063` suggests splitting startup
  directives out, because "edit items, then `/reload`" cannot work;
- `worldgen` is stricter: the worldgen registry is read before the server object
  exists, and `/reload` also reports `UY064` (see [loot-worldgen.md](loot-worldgen.md));
- you can still group files under `startup/` and `server/` for human readers.

## Migrating a KubeJS project

1. The **registration** part of `startup_scripts/*.js` becomes `items` / `blocks`
   in `scripts/startup/*.yaml`;
2. **recipes/tags** from `server_scripts/*.js` become `scripts/server/*.yaml`;
3. `client_scripts/*.js` has **no equivalent**: models and language are generated;
   keep client behaviour in KubeJS.

## Boundaries

- No `client/` folder: there is no client script semantics here (we generate
  assets, not behaviour).
- No "folder decides phase": that turns something statically decidable into a
  convention that fails silently.
- Each reload writes `config/uniyaml/phases.json`:
  `{files: {relative path: startup|data|runtime|mixed}, counts, mixed}`. It is kept
  separate from `manifest.json` so phase information cannot change the
  cross-loader byte identity of the manifest.
