# 第三方组件与数据许可

UniYAML 自身代码使用 MIT（见 `LICENSE`）。本文件列出随仓库/发行物分发的第三方内容。

## SnakeYAML 2.2

- 用途：YAML 解析；类文件被直接放入 mod jar 的 `org/yaml/**`
- 许可证：Apache License 2.0
- 版权：SnakeYAML contributors
- 来源：https://bitbucket.org/snakeyaml/snakeyaml
- 许可证全文：`licenses/Apache-2.0.txt`，jar 内为 `META-INF/LICENSE-snakeyaml.txt`

Apache-2.0 要求分发时附带许可证副本；本项目未修改 SnakeYAML 源码，
只通过 `Yaml12Resolver` 子类调整标量解析规则。

## 汉字拼音表

- 文件：`src/main/resources/uniyaml-pinyin.tsv`
- 来源：由 [mozillazg/pinyin-data](https://github.com/mozillazg/pinyin-data) 的
  `pinyin.txt` 生成（取每个字的首个读音、去声调、只保留 BMP 字符）
- 许可证：MIT（pinyin-data 仓库声明），底层数据来自
  [Unicode Unihan Database](https://www.unicode.org/charts/unihan.html)，
  适用 Unicode License v3
- 许可证全文：`licenses/MIT-pinyin-data.txt`、`licenses/Unicode-3.0.txt`，
  jar 内为 `META-INF/THIRD-PARTY-NOTICES.md`

## Gradle Wrapper

- 文件：`gradle/wrapper/gradle-wrapper.jar`
- 许可证：Apache License 2.0（Gradle 项目）
- 仅用于构建，不进入 mod jar

## 不随本项目分发的依赖

- Minecraft / NeoForge / Fabric / Create：仅作为编译或开发时依赖；
  mod jar 不包含它们的代码或资源。
- `demo/instance/` 下的第三方 mod jar：被 `.gitignore` 排除，不属于源码发行物。

## 项目自身许可证

- 根目录 `LICENSE`：MIT
- `gradle.properties`：`mod_license=MIT`（NeoForge 元数据使用）
- `fabric.mod.json`：MIT
- `vscode/package.json`：MIT
