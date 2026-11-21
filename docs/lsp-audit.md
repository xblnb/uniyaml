# UniYAML LSP 功能审计（与 ProbeJS 对照）

> 审计时间：2026-11-21。结论只基于本仓库代码、`initialize` 实际返回的能力、客户端注册的 provider，以及本机 VS Code 实测；ProbeJS 则基于其公开 README/文档和 VS Code 公开 API 能力边界。

## 1. 统计口径

### 服务端 `initialize` 能力

实际返回：

| 能力 | 状态 |
| --- | --- |
| `textDocumentSync` | 全量同步 |
| `completionProvider` | 支持，触发字符 `空格 : $ { / .` |
| `hoverProvider` | 支持 |
| `definitionProvider` | 支持 |
| `documentSymbolProvider` | 支持 |
| `foldingRangeProvider` | 支持 |
| `documentHighlightProvider` | 支持 |
| `referencesProvider` | 支持 |
| `renameProvider` | 支持，含 `prepareProvider` |
| `codeActionProvider` | 支持 |
| `documentLinkProvider` | 支持 |
| `workspaceSymbolProvider` | 支持 |
| `semanticTokensProvider` | 支持，full |
| `inlayHintProvider` | 支持 |
| `documentFormattingProvider` | 支持 |
| `codeLensProvider` | 支持 |
| `selectionRangeProvider` | 支持 |
| `diagnosticProvider` | 支持，full report |

共 18 项。

### 客户端注册的 VS Code provider

共 16 个：

- Completion
- Hover
- Definition
- DocumentSymbol
- FoldingRange
- DocumentHighlight
- Reference
- Rename（含 prepare）
- DocumentLink
- WorkspaceSymbol
- InlayHints
- DocumentFormatting
- CodeLens
- SelectionRange
- SemanticTokens
- CodeActions

另有：

- 诊断集合：服务端 push + 保存时 pull；
- 状态栏；
- QuickPick 物品选择器；
- 编辑器行内物品/方块图标；
- `showRecipeJson`、`replaceWithExample`、`triggerSuggest`、`pickItem` 等命令。

### 规则与诊断规模

- 唯一诊断码：**80 个**（`UY001`–`UY116` 中的已使用集合）。
- 自动 Quick Fix：**11 类**（UY025/113/090/092/040/003/024/006/026/038/008/004）。
- 补全数据源：**19 个构造器**，覆盖指令、模板、类型、字段、物品、方块、流体、标签、拼音、universe、资源、战利品表、datapack、include、变量等。

## 2. UniYAML LSP 已实现功能

### 2.1 编辑辅助

| 功能 | 行为 |
| --- | --- |
| 补全 | 指令、配方模板、类型、字段、物品/方块/流体、标签、datapack 路径、loot 表、include 文件、变量 |
| 中文/拼音补全 | 中文名、全拼、首字母；中文名优先 |
| Hover | 指令、字段、类型、契约、变量、include、已声明 id、物品本地化名、标签成员、配方产出/使用 |
| 跳转定义 | 模板、变量、include、已声明 id；工作区索引兜底 |
| 引用/重命名 | id 与变量；跳过注释；跨文件；重命名前检查 |
| 文档符号 | 层级 DocumentSymbol；可切换为展开 include 的扁平 Outline |
| 折叠 | 节点与连续注释块 |
| 高亮 | 当前 id 的所有出现 |
| 语义 token | AST 驱动的 namespace/property/number/keyword |
| Inlay Hint | `${VAR}` 值；include/extends 目标文件名或“缺失” |
| 格式化 | 2 空格缩进、块标量缩进、行内注释两空格、flow 不重排 |
| CodeLens | 配方查看 JSON；物品/方块/进度/战利品/标签复制 id；loot.modify 目标表 |
| Selection Range | 词 → 行 → 同缩进块 → 全文 |
| Document Link | `!include` / `extends` 路径可点击，含 `key: !include` |
| Code Action | 80 个诊断上的 11 类确定性 Quick Fix；UY110 创建 include 文件；UY028 重命名声明 |
| 诊断 | 语法、指令、字段、类型、id、标签、include、变量、契约、universe、datapack、loot 等 |
| Pull Diagnostics | `textDocument/diagnostic` full report；客户端保存时主动拉取 |
| 安全删除 | 配方 CodeLens / 命令；删除前 QuickPick 影响摘要；确认后 `WorkspaceEdit` |
| 影响分析 | `uniyaml/impact`：配方层唯一来源、替代来源、删除范围；只读报告 |
| 行内图标 | 物品/方块 id 前绘制本地 16×16 贴图 |
| QuickPick | `Ctrl+Alt+I`，带贴图、中文名、id 过滤 |

### 2.2 UniYAML 特有

- `!include` 递归、`extends` 深合并、`vars` 作用域、`${VAR}` / `{{ VAR | default() }}` 插值；
- 契约库（`contracts/auto-*.json`）驱动模组配方字段补全与校验；
- `registry.json` / `recipes.json` / `names.*.json` / `universe.json` / `client.json` 离线快照；
- universe 引用、资产引用、datapack 路径、战利品表修改；
- 模板生成的配方 JSON 预览与“替换为当前示例”；
- 资源不存在时提示，不静默通过。

## 3. 与 ProbeJS 对照

### 3.1 ProbeJS 是什么

ProbeJS 的公开 README 描述是：

> A data dumper and typing generator for the KubeJS functions, constants and classes.

它生成 TypeScript 类型声明，实际补全/跳转/类型检查主要由 **VS Code 的 TypeScript 语言服务**完成；扩展还维护与运行中 Minecraft 实例的连接。它不是 YAML LSP。

### 3.2 功能矩阵

| 维度 | UniYAML | ProbeJS | 判断 |
| --- | --- | --- | --- |
| 目标语言 | YAML DSL | KubeJS JavaScript/TypeScript | 不同赛道 |
| 物品/方块 id 补全 | 有，中文/拼音 | 有，TS literal 补全 | 平手（各有侧重） |
| 标签/流体补全 | 有 | 有 | 平手 |
| 配方类型/字段补全 | 有，契约驱动 | 通过生成的 TS 类型 | 平手 |
| Java 类/方法/事件补全 | **没有** | 有，ProbeJS 核心能力 | **未达标** |
| JS/TS 类型检查 | **没有** | 有，TS 语言服务 | **未达标** |
| YAML 语法/语义诊断 | 有，80 个 UY 码 | 不适用 | **超出** |
| YAML Quick Fix | 有，11 类 | 不适用 | **超出** |
| YAML 格式化 | 有 | 不适用 | **超出** |
| include/extends/变量 | 有 | 否（TS 模块/类型系统不同） | **超出** |
| 配方 JSON 预览 | 有 | 有限/需额外工具 | **领先** |
| 文档符号/折叠 | 有 | TS 提供 JS 符号 | 平手 |
| 引用/重命名 | 有，id/变量 | TS 提供 | 平手 |
| 语义 token | 有，YAML AST | TS 提供 JS | 平手 |
| 行内图标 | 有，本地贴图 | 未从公开源码确认 | 无法判定 |
| 补全列表行内图标 | **不支持**（VS Code 公开 API 限制） | 若存在则非标准 `CompletionItem` | 同等受限 |
| 离线工作 | 有，快照驱动 | 依赖 dump/连接 | **领先** |
| 实时连接游戏 | 无，快照 | 有 | **未达标** |
| 多语言/多根工作区 | 基础支持 | 依赖 TS 工作区 | 未验证 |

### 3.3 结论

**如果“达标”指“做一个成熟的 Minecraft YAML DSL IDE”：基本达标。**

- 编辑、导航、诊断、修复、格式化、include、模板、图标、离线快照都已闭环；
- 在 YAML 校验和 Quick Fix 上明显强于 ProbeJS（ProbeJS 根本不做 YAML）。

**如果“达标”指“功能覆盖 ProbeJS 的 KubeJS JS 开发体验”：未达标。**

- 没有 Java 类/方法/事件补全；
- 没有 JS/TS 类型检查、签名帮助、调用层级、类型层级；
- 没有实时游戏连接；
- 这些不是当前 YAML LSP 补几行能补上的，需要单独的 TS/JS 语言服务或类型声明生成器。

## 4. 仍是缺口的通用 LSP 能力

按优先级：

1. **P0：include 片段误报（已修复）**  
   `lsp_ingredients.yaml` 作为 `!include` 的列表片段，单独打开曾报 `UY007 根节点必须是映射`。现在 push 与 pull 诊断都会识别“被 include 的片段”，并跳过 UY007；实测 `textDocument/diagnostic` 返回空数组。

2. **P1：通用 LSP 完整性**
   - `textDocument/rangeFormatting`
   - `textDocument/onTypeFormatting`
   - `completionItem/resolve`
   - `codeAction/resolve`
   - `semanticTokens/range`
   - `inlayHint/resolve`
   - `workspace/diagnostic`
   - `workspace/willRenameFiles`
   - `textDocument/signatureHelp`（YAML 下价值有限）
   - `textDocument/typeDefinition` / `implementation`（YAML 下不适用）

3. **P2：ProbeJS 对标**
   - 生成 KubeJS/Java API 的 TypeScript 声明；
   - 或给 UniYAML 增加 JS 脚本模式，接 TS 语言服务；
   - 实时连接游戏，替代“导出后重启编辑器”的快照刷新。

4. **P3：工程化**
   - 客户端 UI 自动化测试；
   - 多根工作区、远程/容器路径；
   - 大工程性能基准（当前 50 mod 快照下 LSP p95 ≈ 83ms，详见历史记录）。

## 5. 证据

- 服务端能力：`LspMain.serverCapabilities()` 实际 `initialize` 返回。
- 客户端 provider：`vscode/extension.js` 中 16 个 `vscode.languages.register*`。
- 诊断码：源码中 80 个唯一 `UY` 码。
- Quick Fix：`QuickFixer.java` 的 11 个 `case`。
- 实测：
  - `five-minute.ps1` 全绿；
  - NeoForge/Fabric 构建通过；
  - VS Code 截图：CodeLens/Inlay、展开 Outline、QuickPick 图标、字段行内图标。
- 截图：
  - `docs/screenshots/lsp-code-lens-inlay.png`
  - `docs/screenshots/lsp-expanded-outline.png`
  - `docs/screenshots/lsp-quickpick-icons.png`
  - `docs/screenshots/lsp-inline-item-icons.png`

## 6. ProbeJS 参考资料

- [ProbeJS README](https://github.com/Prunoideae/ProbeJS/blob/1.21/README.md)
- [ProbeJS 扩展使用说明](https://github.com/Prunoideae/ProbeJS/blob/1.21/docs/extension-usage/page.md)
- [ProbeJS 官方文档](https://kubejs.com/wiki/addons/probejs)

> 未从 ProbeJS 公开源码确认其补全列表图标的具体实现；本审计只依据其公开描述和 VS Code 稳定 API 的字段边界。稳定版 `CompletionItem` 没有 `iconPath`，因此“补全列表行内贴图”不能作为普通扩展能力。
