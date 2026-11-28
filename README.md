![UniYAML](docs/banner.png)

# UniYAML

[![Minecraft](https://img.shields.io/badge/Minecraft-1.21.1-62B47A?style=flat-square)](https://www.minecraft.net/)
[![Loaders](https://img.shields.io/badge/Loaders-NeoForge%20%7C%20Fabric%20%7C%20Forge-8A7BE8?style=flat-square)](#supported-versions)
[![License](https://img.shields.io/badge/License-MIT-F2A6D9?style=flat-square)](LICENSE)

**Note: if you are a pack developer or server admin, start with the
[documentation](docs/README.md) instead of this file.**

## Introduction

UniYAML is a Minecraft mod that lets you describe content in **YAML** instead of
writing code or hand-editing datapack JSON. Recipes, tags, items, blocks, loot
tables, advancements, ore worldgen and event handlers all live in
`config/uniyaml/scripts/`, and UniYAML compiles them into a normal datapack that the
game loads natively.

What sets it apart from a plain "JSON with comments" layer is the tooling around it:
a real language server for completion and diagnostics, contract files measured from
each mod's own recipe codecs, and a precompile check that starts a headless game and
reports back **what the game actually rejected**, mapped to the YAML line.

## Why YAML instead of JavaScript

- **It is data, so it can be checked.** Every value has a schema, so completion,
  reference checks and cycle analysis work without running the game.
- **It is stable across loaders.** Generated JSON is deterministic: the same script
  set produces byte-identical datapacks on NeoForge, Fabric and Forge.
- **It is reviewable.** Files diff cleanly, which matters for a modpack kept in a
  repository.
- **It does not fight other mods.** Event behaviour still belongs to scripting mods
  such as KubeJS; UniYAML owns the data side and exposes a read-only Java API those
  mods can call.

## Features

| | |
| --- | --- |
| **Content as data** | `recipes`, `recipe_remove`, `recipes_patch`, `tags`, `items`, `blocks`, `loot`, `advancement`, `worldgen`, `on` (events), `datapack` (raw JSON), `generate`, `assert`, `topology`, `log`, `debug` |
| **Composition** | `!include` fragments, `extends` deep merge, file variables (`${var}`, `${var:-fallback}`, `{{ var }}`), runtime templates (`${player.name}`, `${vars.x}`) |
| **Real contracts** | `/uniyaml probe all` measures every recipe type against the game's own codec and writes contract files; fields, shapes and required flags then drive completion and validation |
| **Editor support** | VS Code extension with completion, hover, go to definition, references, rename, symbols, semantic highlighting, quick fixes, formatting, inlay hints, inline item icons and a one-click precompile |
| **Precompile** | A headless game run that diffs *expected* against *actually loaded* recipes, advancements, loot tables and tags, then points at the YAML file, line and column |
| **Offline snapshots** | Registry, recipe, name and universe snapshots let the editor work without launching the game; a three-second `--scan` covers items, blocks and tags before the first launch |
| **Deterministic output** | Content hashes and manifests make cross-loader differences visible instead of silent |
| **Safety** | YAML is parsed with a safe constructor and hard alias/nesting/size limits; ids cannot escape the output directory; path traversal is rejected |

## Supported versions

| Loader | Minecraft | Jar |
| --- | --- | --- |
| NeoForge 21.1.x | 1.21.1 | `uniyaml-neoforge-1.21.1-*.jar` |
| Fabric Loader 0.16+ (Fabric API) | 1.21.1 | `uniyaml-fabric-1.21.1-*.jar` |
| Forge 52.x | 1.21.1 | `uniyaml-forge-1.21.1-*.jar` |

Minecraft 1.20.1 support is in progress. Download the jars from
[Releases](https://github.com/xblnb/uniyaml/releases).

## Five-minute start

1. Put the jar for your loader into the instance's `mods/` folder.
2. Start the game or server once. UniYAML creates
   `config/uniyaml/scripts/example.yaml` and writes its snapshots next to it.
3. Edit the file:

   ```yaml
   recipes:
     uniyaml:ruby_block_from_shards:
       type: minecraft:crafting_shaped
       pattern: ["RRR", "RRR", "RRR"]
       key:
         R: {item: uniyaml:ruby}
       result: {item: uniyaml:ruby_block, count: 1}
   ```

4. In game, run `/uniyaml reload`, then `/uniyaml status`. Status tells you what is
   still missing (a snapshot, or contracts for modded recipe types).
5. Optional: `/uniyaml probe all` makes modded recipe types participate in
   validation; `/uniyaml errors` shows diagnostics from the last reload.

## Editor setup

Open the instance folder in VS Code and install the extension from the `vscode/`
directory of this repository:

```powershell
.\tools\vscode.ps1        # Windows: copies the extension into %USERPROFILE%\.vscode\extensions
```

On other platforms, copy `vscode/` into your VS Code extensions directory. The
extension finds `mods/uniyaml-*.jar` by walking up from `config/uniyaml`, so there is
no classpath to configure.

To get the strictest check without leaving the editor, run **UniYAML: Precompile**
(`Ctrl+Alt+P`). It starts a windowless game from your own instance and puts
everything the game rejected into the Problems panel, pointing at the YAML line.

## Commands

| Command | What it does |
| --- | --- |
| `/uniyaml reload [file]` | reload scripts from disk |
| `/uniyaml status` | script directory, active files, directives, and what is still missing |
| `/uniyaml errors` | diagnostics from the last reload |
| `/uniyaml docs [directive]` | field documentation for a directive |
| `/uniyaml probe all` | regenerate contract files from the game's recipe codecs |

All of them require permission level 2.

## Documentation

- [docs/README.md](docs/README.md) — documentation index
- [docs/yaml.md](docs/yaml.md) — the YAML dialect
- [docs/folders.md](docs/folders.md) — where files go
- [docs/datapack.md](docs/datapack.md) — raw datapack output
- [docs/special-recipes.md](docs/special-recipes.md) — recipe shorthands
- [docs/loot-worldgen.md](docs/loot-worldgen.md) — loot tables and ore worldgen
- [docs/composition.md](docs/composition.md) — includes, variables, deep merge
- [docs/precompile.md](docs/precompile.md) — the headless validation run
- [docs/lsp.md](docs/lsp.md) — language server features
- [docs/loaders.md](docs/loaders.md) — loader differences
- [docs/security-perf.md](docs/security-perf.md) — performance and safety notes

## Building from source

```bash
./gradlew build                     # NeoForge
./gradlew -p fabric build           # Fabric (UNIYAML_MC=1.20.1 for the old target)
./gradlew -p forge build            # Forge
```

Jars end up in `build/libs`, `fabric/build/libs` and `forge/build/libs`. The offline
linter needs no game installation:

```bash
./tools/lint.ps1                    # validate examples/scripts
./tools/lint.ps1 --schema           # print the JSON Schema
```

## Issues and feedback

Bugs and feature requests go to [Issues](https://github.com/xblnb/uniyaml/issues).
When reporting a problem with content the game rejected, include the output of
`/uniyaml errors` or the `config/uniyaml/last-run.diag` report from a precompile run.

## Contributing

Pull requests are welcome. Please run the checks before opening one:

```bash
./gradlew build
./tools/lint.ps1 --safety-check
./tools/typecheck.ps1
node tools/lsp-context-probe.js
```

Keep the shared code free of loader-specific APIs, keep generated output
deterministic, and prefer extending an existing directive over adding a new one.

## License

MIT — see [LICENSE](LICENSE). Third-party components and data are listed in
[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
