# Third-party components and data

UniYAML itself is MIT licensed (see `LICENSE`). This file lists third-party
content that ships with the repository or the mod jar.

## SnakeYAML 2.2

- Purpose: YAML parsing. Its classes are unpacked into the mod jar under `org/yaml/**`.
- License: Apache License 2.0
- Copyright: SnakeYAML contributors
- Source: https://bitbucket.org/snakeyaml/snakeyaml
- License text: `licenses/Apache-2.0.txt`; inside the jar: `META-INF/LICENSE-snakeyaml.txt`

Apache-2.0 requires the license text to accompany distributions. UniYAML does not
modify SnakeYAML; scalar resolution is changed by a `Yaml12Resolver` subclass.

## Chinese pinyin table

- File: `src/main/resources/uniyaml-pinyin.tsv`
- Source: generated from [mozillazg/pinyin-data](https://github.com/mozillazg/pinyin-data)
  `pinyin.txt` (first reading per character, tone stripped, BMP only)
- License: MIT (pinyin-data repository); the underlying data comes from the
  [Unicode Unihan Database](https://www.unicode.org/charts/unihan.html),
  covered by the Unicode License v3
- License text: `licenses/MIT-pinyin-data.txt`, `licenses/Unicode-3.0.txt`;
  inside the jar: `META-INF/THIRD-PARTY-NOTICES.md`

## Gradle Wrapper

- Files: `gradlew`, `gradlew.bat`, `gradle/wrapper/*`
- License: Apache License 2.0 (license text: `licenses/Apache-2.0.txt`)

## Not distributed

Minecraft, NeoForge, Fabric Loader and the mods used by the example modpack are
not redistributed here. They are downloaded by Gradle/the launcher at build or
run time and remain under their own licenses.
