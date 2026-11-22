# UniYAML

A YAML-driven scripting and customization layer for Minecraft. Describe recipes,
items, blocks, loot, advancements, worldgen and event handlers in YAML files; the
mod compiles them into a datapack, validates them with the game's own loaders, and
gives you editor completion and diagnostics while you type.

**Supported in this release:** Minecraft **1.21.1** on **NeoForge** and **Fabric**
(two separate jars). Minecraft 1.20.1 support is in progress.

中文说明见 [README.zh-CN.md](README.zh-CN.md)。

## Install

| Loader | File | Requires |
| --- | --- | --- |
| NeoForge | `uniyaml-neoforge-1.21.1-*.jar` | NeoForge 21.1.x, Java 21 |
| Fabric | `uniyaml-fabric-1.21.1-*.jar` | Fabric Loader 0.16+, Fabric API, Java 21 |

Drop the jar into your instance's `mods/` folder. Nothing else to configure.

## Five-minute quick start

1. Start the game (or server) once. UniYAML creates
   `config/uniyaml/scripts/example.yaml` and writes its snapshots to
   `config/uniyaml/`.
2. Open that file and change `count` from `1` to `4`.
3. In game, run `/uniyaml reload`, then `/uniyaml status`. Status tells you what is
   still missing (a snapshot, or contracts).
4. Optional: `/uniyaml probe all` makes **modded recipe types** participate in
   validation; `/uniyaml docs recipes` lists fields; `/uniyaml errors` shows the
   diagnostics from the last reload.
5. Editor: open the instance folder in VS Code with the UniYAML extension. It finds
   `mods/uniyaml-*.jar` automatically (no classpath setup) and follows the game
   language.
6. Want the strictest check? Run **UniYAML: Precompile** (`Ctrl+Alt+P`) in VS Code.
   It starts a headless game from your own instance and puts everything the game
   actually rejected into the Problems panel, pointing at the YAML line.

## What you can write

| Directive | Purpose |
| --- | --- |
| `recipes` | Crafting, smelting, smithing and modded recipe types |
| `recipe_remove`, `recipes_patch` | Remove or rewrite recipes that already exist |
| `tags` | Item / block / fluid tags |
| `items`, `blocks` | Items and blocks with models, textures, lang and tags |
| `loot` | Loot tables, including edits to existing ones |
| `advancement` | Advancements / achievements |
| `worldgen` | Ore features (configured + placed + biome modifier) |
| `on` | Event subscriptions with conditions and actions |
| `datapack` | Raw datapack / resource pack JSON |
| `generate` | Repeat a directive over a data source |
| `assert` | Declarative checks over the generated content |
| `topology` | Exceptions for recipe cycle / orphan analysis |
| `log`, `debug` | Quick sanity checks |

Scripts also support `!include`, `extends`, file variables and runtime templates
(`${player.name}`, `${vars.x}`).

## Editor support

The VS Code extension (in `vscode/`) provides completion, hover, go to definition,
references, rename, symbols, semantic highlighting, quick fixes, an outline and
the one-click precompile above. Everything works offline from the snapshots the
mod exports.

## Validation, in three layers

1. **Editor / CLI** — directive rules, field shapes, templates, includes, references.
2. **Precompile** — a real headless game loads the content; the diff between what
   you generated and what the game actually accepted is the verdict, with the
   game's own error text attached.
3. **Runtime** — `/uniyaml reload` reports the same UY codes in game; `errors` and
   `status` explain what to fix.

## Documentation

- [docs/yaml.md](docs/yaml.md) — YAML dialect and file layout
- [docs/datapack.md](docs/datapack.md) — what gets generated
- [docs/contracts-spec.md](docs/contracts-spec.md) — contract file format
- [docs/lsp.md](docs/lsp.md), [docs/quickfix.md](docs/quickfix.md) — editor features
- [docs/precompile.md](docs/precompile.md) — the headless validation run
- [docs/loaders.md](docs/loaders.md) — NeoForge / Fabric specifics
- [docs/snapshots.md](docs/snapshots.md) — registry, loot and recipe snapshots
- [docs/security-perf.md](docs/security-perf.md) — performance and safety notes

## Build from source

```bash
./gradlew build                       # NeoForge jar -> build/libs/
./gradlew -p fabric build             # Fabric jar  -> fabric/build/libs/
```

The offline linter needs no game installation:

```bash
./tools/lint.ps1                      # validate examples/scripts
./tools/lint.ps1 --schema             # print the JSON Schema
./tools/lint.ps1 --emit out examples/scripts
```

Release packaging (both jars, licenses, checksums):

```powershell
.\tools\release.ps1
```

## Status

Early but usable: the release target is Minecraft 1.21.1 on NeoForge and Fabric.
Minecraft 1.20.1 support (Fabric first, then Forge) is being added; Forge for
1.21.1 is not released yet.

## License

MIT — see [LICENSE](LICENSE). Third-party components and data are listed in
[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
