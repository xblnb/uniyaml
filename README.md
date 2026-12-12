![UniYAML](banner.png)

# UniYAML

[![Minecraft](https://img.shields.io/badge/Minecraft-1.21.1-62B47A?style=flat-square)](https://www.minecraft.net/)
[![Loaders](https://img.shields.io/badge/Loaders-NeoForge%20%7C%20Fabric%20%7C%20Forge-8A7BE8?style=flat-square)](https://github.com/xblnb/uniyaml/releases)
[![License](https://img.shields.io/badge/License-MIT-F2A6D9?style=flat-square)](LICENSE)
[![Discord](<https://img.shields.io/badge/Discord-Join the server-5865F2?style=for-the-badge&logo=discord&logoColor=white>)](https://discord.gg/sg7anjA7T)

## Introduction

UniYAML is a Minecraft mod that lets you describe content in YAML instead of writing
code or hand-editing datapack JSON. Recipes, tags, items, blocks, loot tables,
advancements, ore worldgen and event handlers all live in `config/uniyaml/scripts/`,
and UniYAML compiles them into a normal datapack that the game loads natively.

What sets it apart from a plain "JSON with comments" layer is the tooling around it:
a language server with completion and diagnostics, contract files measured from each
mod's own recipe codecs, and a precompile check that starts a headless game and tells
you **what the game actually rejected**, down to the YAML line.

```yaml
recipes:
  uniyaml:ruby_block_from_shards:
    type: minecraft:crafting_shaped
    pattern: ["RRR", "RRR", "RRR"]
    key:
      R: {item: uniyaml:ruby}
    result: {item: uniyaml:ruby_block, count: 1}
```

## Features

- **Content as data** — recipes, tags, items, blocks, loot, advancements, worldgen and
  events, described in YAML and compiled to standard datapack JSON.
- **Multiblocks as data** — describe a machine or ritual shape with any mod's blocks, tags
  and states, patch an existing pattern, or remove it. One matcher decides in the editor and
  in game.
- **Patch what a mod already ships** — change stack size, durability, rarity, food or glint of
  any existing item from YAML, and `/uniyaml hand` writes the patch for the item you hold.
- **Checked while you type** — completion, diagnostics, references, rename and quick
  fixes from a real language server, backed by snapshots so the game is optional.
- **Measured contracts** — one command probes every recipe type against the game's own
  codec, so modded recipe fields are completed and validated for real.
- **Precompile** — a headless game run diffs expected content against what actually
  loaded, then points at the file, line and column that caused the problem.
- **Safe by default** — safe YAML parsing with hard limits, validated ids, and no way
  to write outside the output directory.
- **The same output everywhere** — one script set produces byte-identical datapacks on
  NeoForge, Fabric and Forge.

## Download

Jars are published on the [Releases](https://github.com/xblnb/uniyaml/releases) page:
NeoForge 21.1.x, Fabric (with Fabric API) and Forge 52.x, all for Minecraft 1.21.1.

Put the jar in `mods/`, start the game once, edit
`config/uniyaml/scripts/example.yaml`, then run `/uniyaml reload` in game. That is the
whole setup.

## Building

```bash
./gradlew build            # NeoForge
./gradlew -p fabric build  # Fabric
./gradlew -p forge build   # Forge
```

## Issues

Found a bug or want a feature? [Open an issue](https://github.com/xblnb/uniyaml/issues).
If the game rejected your content, include the output of `/uniyaml errors`.

## License

MIT — see [LICENSE](LICENSE). Third-party components and data are listed in
[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
