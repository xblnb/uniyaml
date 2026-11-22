# License and provenance audit

Scope: Git-tracked sources, resources, build scripts, LSP/VS Code extension. The
gitignored `demo/instance`, `runs/` and `x-lint/` are excluded.

## Summary

| Item | Finding | Risk |
| --- | --- | --- |
| Copied code from other mods / LSPs | static checks found no verbatim copies; style and history are consistent | low (but cannot prove "independent creation") |
| SnakeYAML (embedded in the jar) | Apache-2.0, previously shipped **without a license copy**; added | fixed |
| Chinese pinyin table | the original source was undocumented; regenerated from pinyin-data (MIT) + Unihan (Unicode License) | fixed |
| Project license | unified on MIT (root `LICENSE`, NeoForge, Fabric, extension) | fixed |
| Vanilla blockstate templates | bundled templates removed; variants are generated locally by `BlockStateTemplates` | fixed |
| VS Code extension | `package.json` gained `"license": "MIT"` | fixed |
| Tracked build/run logs | several `*-out.txt` / `*-run.txt` were committed | low (hygiene; may contain third-party debug output) |
| js-yaml | used for local evaluation only, never inside the mod jar | none |

## 1. Code provenance

Method:

- searched for `Copyright`, `SPDX`, `Licensed under`, `Spyglass`, `KubeJS`,
  `datapack-language-server` markers;
- manually sampled `src/main/java` and `fabric/src/main/java`;
- compared against the commit history.

Result:

- no file or class copied verbatim from another mod or LSP;
- `MultiPackResourceManagerMixin` is the usual way to inject a resource pack on Fabric
  and carries no third-party header;
- KubeJS is referenced only in API compatibility notes and examples, never copied;
- the embedded `org/yaml/**` is **SnakeYAML bytecode as-is**: third-party, not original
  code.

**This does not prove "absolutely independent creation"**; any future external code must
keep its copyright header and be recorded in `THIRD_PARTY_NOTICES.md`.

## 2. SnakeYAML

- version 2.2, Apache-2.0;
- `build.gradle` unpacks `org/yaml/**` into the NeoForge jar; Fabric uses jar-in-jar
  (`META-INF/jars/snakeyaml-2.2.jar`);
- before the fix the jar had no Apache-2.0 copy, violating Apache-2.0 section 4;
- after the fix:
  - `src/main/resources/META-INF/LICENSE-snakeyaml.txt` (full Apache-2.0 text)
  - `META-INF/THIRD-PARTY-NOTICES.md`
  - Fabric's `processResources` also includes both files explicitly.

SnakeYAML's sources are unmodified; `Yaml12Resolver` is a separate subclass.

## 3. Pinyin data

- the original `uniyaml-pinyin.tsv` had no provenance and could not be shown to be
  redistributable;
- it is now generated from
  [mozillazg/pinyin-data](https://github.com/mozillazg/pinyin-data) `pinyin.txt`
  (first reading, tones stripped, BMP characters only);
- that repository is MIT; the underlying Unihan data is under the Unicode License v3;
- full license texts: `licenses/MIT-pinyin-data.txt`, `licenses/Unicode-3.0.txt`;
- note: Git history still contains the old table; if the repository is published and the
  old data is a concern, either rewrite history or accept the record.

## 4. Project license (now unified on MIT)

- root `LICENSE`: MIT;
- `gradle.properties`: `mod_license=MIT`;
- NeoForge `neoforge.mods.toml`: uses `${mod_license}`;
- Fabric `fabric.mod.json`: `"license": "MIT"`;
- VS Code `package.json`: `"license": "MIT"`.

The only historical leftover is the old pinyin table in Git history; current artifacts
no longer contain it.

## 5. Vanilla assets (removed)

`src/main/resources/uniyaml-templates/blockstates/` used to bundle variant tables for
buttons, fences, stairs and walls. Now:

- the template JSON is gone from both the repository and the jar;
- variant tables are generated locally by `BlockStateTemplates` from block-state
  properties;
- build scripts no longer reference `uniyaml-templates`;
- both the NeoForge and Fabric jars are confirmed to contain no `blockstates` resources.

## 6. Other notes

- `vscode/package.json` used to lack a `license` field; add it before publishing the
  extension.
- The repository used to track `client-out*.txt`, `create-run*.txt`, `fabric-run*.txt`
  and similar logs; they were removed and ignored. They were not a licensing problem, but
  they widened what gets distributed.
- `gradle/wrapper/gradle-wrapper.jar` is Gradle's Apache-2.0 build tool, used for
  building only and not included in the mod jar.
- Third-party mod jars under `demo/instance` are not tracked; if you redistribute a
  modpack separately, follow each mod's license (especially All Rights Reserved mods).
