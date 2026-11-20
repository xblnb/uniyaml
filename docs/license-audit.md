# 许可证与来源审计

审计范围：Git 跟踪的源码、资源、构建脚本、LSP/VS Code 扩展；不包含 `.gitignore` 的
`demo/instance`、`runs/`、`x-lint/`。

## 结论摘要

| 项目 | 结论 | 风险 |
| --- | --- | --- |
| 是否抄其他 mod / LSP 的代码 | 静态检查未发现逐字复制；代码风格与提交历史一致 | 低（但无法证明“独立创作”） |
| SnakeYAML（嵌入 jar） | Apache-2.0，之前**没有附带许可证副本**；已补 | 已修复 |
| 汉字拼音表 | 原来源未记录；已改用 pinyin-data（MIT）+ Unihan（Unicode License）重新生成 | 已修复 |
| 项目自身许可证 | **不一致**：NeoForge `All Rights Reserved`，Fabric `MIT`，根目录无 `LICENSE` | **高，未修复** |
| 原版 blockstate 模板 | `uniyaml-templates/blockstates/*.json` 与官方变体表高度一致，构建脚本注释也写“官方” | **中高，需法务确认** |
| VS Code 扩展 | `package.json` 无 `license` 字段 | 中（发布扩展前必须补） |
| 跟踪的构建/运行日志 | 多个 `*-out.txt`、`*-run.txt` 被提交 | 低（仓库卫生，可能含第三方调试输出） |
| js-yaml | 只用于本地评估，未进入 mod jar | 无 |

## 1. 代码来源

检查方式：

- 全量搜索 `Copyright`、`SPDX`、`Licensed under`、`Spyglass`、`KubeJS`、
  `datapack-language-server` 等来源标记；
- 对 `src/main/java`、`fabric/src/main/java` 人工抽查；
- 对照提交历史。

结果：

- 没有发现从其他 mod/LSP 逐字复制的文件或类；
- `MultiPackResourceManagerMixin` 是 Fabric 资源包注入的常规写法，没有第三方头；
- 引用 KubeJS 只出现在 API 兼容说明和示例中，没有复制 KubeJS 实现；
- 嵌入的 `org/yaml/**` 是 **SnakeYAML 原样字节码**，属于第三方，不是原创代码。

**不能据此证明“绝对独立创作”**；如果后续引入外部代码，必须保留版权头并在
`THIRD_PARTY_NOTICES.md` 记录。

## 2. SnakeYAML

- 版本 2.2，Apache-2.0；
- `build.gradle` 把 `org/yaml/**` 展开进 NeoForge jar；Fabric 用 jar-in-jar
  （`META-INF/jars/snakeyaml-2.2.jar`）；
- 修复前：jar 里没有 Apache-2.0 副本，违反 Apache-2.0 §4；
- 修复后：
  - `src/main/resources/META-INF/LICENSE-snakeyaml.txt`（Apache-2.0 全文）
  - `META-INF/THIRD-PARTY-NOTICES.md`
  - Fabric 的 `processResources` 也显式带上这两份文件。

未修改 SnakeYAML 源码；`Yaml12Resolver` 是独立子类。

## 3. 拼音数据

- 原 `uniyaml-pinyin.tsv` 没有来源记录，无法证明可再分发；
- 已改为从 [mozillazg/pinyin-data](https://github.com/mozillazg/pinyin-data)
  的 `pinyin.txt` 生成（取首读音、去声调、仅 BMP 字符）；
- 该仓库为 MIT；底层 Unihan 数据适用 Unicode License v3；
- 许可证全文：`licenses/MIT-pinyin-data.txt`、`licenses/Unicode-3.0.txt`；
- 注意：Git 历史里仍保留旧表，若公开仓库且担心旧数据，需要重写历史或接受历史记录。

## 4. 项目自身许可证（必须处理）

当前：

- `gradle.properties`：`mod_license=All Rights Reserved`
- NeoForge `neoforge.mods.toml`：使用 `${mod_license}` → All Rights Reserved
- Fabric `fabric.mod.json`：`"license": "MIT"`
- 根目录：无 `LICENSE`

这是**自相矛盾**：同一份代码在两个加载器上声明了不同权利。

建议（任选其一，需项目所有者决定）：

1. **MIT**：新增 `LICENSE`（MIT），`mod_license=MIT`，Fabric 保持 MIT，
   扩展 `package.json` 加 `"license": "MIT"`；
2. **Apache-2.0**：新增 `LICENSE`（Apache-2.0），同步两处元数据，并保留 NOTICE；
3. **All Rights Reserved**：Fabric 改为 `All Rights Reserved`，新增
   `LICENSE`（专有声明），明确“仅允许整合包分发/不允许再分发源码”。

在决定前，不应对外宣称“许可证已合规”。

## 5. 原版资源风险

`src/main/resources/uniyaml-templates/blockstates/*.json` 是复合方块模板，
其变体键与旋转角与 Minecraft 原版 blockstate 高度一致；`fabric/build.gradle`
注释直接写了“官方 blockstate 变体表”。

可能的风险：

- 若这些 JSON 是从原版 asset 逐字复制，属于 Mojang 资源再分发，Minecraft EULA
  不允许直接分发游戏资源；
- 若只是“功能所需的属性组合”（face/facing/powered 的排列），可按功能数据抗辩，
  但需要法务确认。

建议：

- 改为由代码生成这些变体表（保留功能，不复制原版文件）；
- 或请律师确认 `blockstates` 的功能性数据属性；
- 至少不要把“官方”作为来源描述写进构建脚本注释。

## 6. 其他

- `vscode/package.json` 没有 `license` 字段；发布扩展前补。
- 仓库跟踪了 `client-out*.txt`、`create-run*.txt`、`fabric-run*.txt` 等日志，
  建议 `git rm` 并加入 `.gitignore`；这些不是许可证问题，但会扩大分发面。
- `gradle/wrapper/gradle-wrapper.jar` 是 Gradle 的 Apache-2.0 构建工具，
  仅用于构建，未进入 mod jar。
- `demo/instance` 下的第三方 mod jar 未跟踪；如果另行打包整合包，需要逐個遵守
  这些 mod 的许可证（尤其是 All Rights Reserved 的 mod）。
