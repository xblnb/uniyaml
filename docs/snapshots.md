# Snapshots: what the editor needs, where it comes from, and what works without launching the game

Completion and reference checks are not guesses about APIs; they are driven by a
**registry snapshot**. This page covers three things: what a snapshot contains, how
it is produced, and how much works with **no game launch at all**.

## 1. Which snapshots exist

| File | Content | Used by |
| --- | --- | --- |
| `config/uniyaml/registry.json` | item / block / fluid ids, item and block tags with members | item completion, `UY040`/`UY041` reference checks, `UY092`, `for_each.tag` |
| `config/uniyaml/names.en_us.json` / `names.zh_cn.json` | item/block display names | localized and pinyin completion, hover names |
| `config/uniyaml/universe.json` | dynamic registry ids (enchantment, biome, structure, damage type, ...) plus loot tables | `UY093`, `attribute:` / `biome:` completion |
| `config/uniyaml/recipes.json` | all recipe ids / types / inputs / outputs | `UY042`/`UY043` topology, item-usage hover, removal impact analysis |
| `config/uniyaml/contracts/` | field contracts per recipe type (codec-measured) | modded recipe field completion and validation (`UY020`/`UY038`/`UY048`) |
| `config/uniyaml/client.json` | client texture index | inline icons, QuickPick icons |

## 2. Three sources

### 2.1 Runtime export (most complete; needs one game launch)

Written after server startup by `RegistryDump` / `UniverseDump` / `NameDump` /
`RecipeDump`; `/uniyaml probe all` adds the contracts. **Contracts can only come
from here** — they are decided by a real codec.

### 2.2 Zero-launch scan (3–4 s, no game running)

```powershell
.\tools\lint.ps1 --scan <instance dir>
.\tools\lint.ps1 --scan <instance dir> --vanilla <vanilla jar> --scan-out <output dir>
```

It only reads jars in the instance (`mods/*.jar` + `versions/<v>/<v>.jar`) and
extracts from static resources:

| Source | Result |
| --- | --- |
| `assets/<ns>/models/item/*.json` | item ids |
| `assets/<ns>/blockstates/*.json` | block ids |
| `assets/<ns>/lang/en_us.json`, `zh_cn.json` | display names (only for ids that exist) |
| `data/<ns>/tags/item|items/*.json` | item tags and members (nested tags are expanded) |
| `data/<ns>/tags/block|blocks/*.json` | block tags and members |
| `data/<ns>/enchantment|damage_type|dimension/*.json` | the matching `universe` registries |
| `data/<ns>/worldgen/biome|structure/*.json` | biomes / structures |

Measured on a 63-mod instance against a game-exported `registry.json`:

| | Runtime | Scan | Recall | Precision |
| --- | ---: | ---: | ---: | ---: |
| Items | 9999 | 11866 | **99.4%** | 83.8% |
| Blocks | 6465 | 6510 | **99.6%** | 98.9% |
| Item tags | 1614 | 1437 | 89% | 100% |
| Block tags | 815 | 632 | 77.5% | 100% |
| Scan time | — | — | 64 jars / **3.5 s** | — |

The extra 16% of items are models that exist in mod jars but are never registered
at runtime (leftovers, shared textures). They only make a reference check pass once,
they never produce a wrong error for the user.

**It never overwrites a real snapshot**: `--scan` writes to the instance's
`config/uniyaml` by default, but if a game-exported snapshot is already there
(detected via `meta.loader` in `universe.json`) it refuses and suggests
`--scan-out`.

### 2.3 Datagen launch (`runData`, intermediate, not wired up yet)

NeoForge's `data` launch target loads ModLauncher and every mod without creating a
world or rendering. It can see **code-side registries** (attributes, effects, sounds
that are not in jars) and could run contract probing inside `GatherDataEvent`; it is
the "game internals only" layer: faster than a full server start, more complete than
a static scan. It is **not** wired up today and is a post-release enhancement.

## 3. How much the LSP loses without a game launch

Same script, three snapshot states (`node tools/lsp-cold-check.js`):

```
            cold        scan        warm
diagnostics UY020,UY004,UY200  UY020,UY040,UY004,UY200  UY038,UY040,UY004,UY200
directives  15          15          15
items       0           60          60
type hover  none        none        yes
UY020       yes         yes         no
UY038       no          no          yes
UY040       no          yes         yes
```

- **Only two things separate scan from warm**: contracts for modded recipe types
  (`UY038`, field completion, type hover) and topology impact (`UY042`/`UY043`,
  which needs a real recipe baseline).
- In other words: **item/block/tag completion and reference checks (the two things
  users hit most) are fully covered by the zero-launch scan**; the rest needs one
  real launch.

## 4. Conclusion

| Option | Time | Coverage | When |
| --- | --- | --- | --- |
| Zero-launch scan | 3–4 s | items/blocks/tags/names/references, most of universe | right after installing a pack, before playing |
| One server start | 30–60 s | plus recipe baseline, contracts, code-side registries | when you need modded recipe validation or topology |
| `runData` (not wired) | TBD | code-side registries plus possible contracts | post-release |

Recommended product behaviour: **run the scan automatically on first install**
(3 seconds, invisible), then let a runtime export overwrite it once the game has
started. "The game was never started" then no longer means "the editor guesses", and
users do not have to start a server first.
