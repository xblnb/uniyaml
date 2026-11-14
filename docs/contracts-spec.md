# UniYAML 契约格式规范 v1

> 状态：草案（Draft 1）。目标是让**任何工具**（不限于 UniYAML 本体）都能生产、校验、合并、编辑契约文件。

## 1. 为什么是标准而不是内部格式

UniYAML 的生态扩展点不是 Java 插件，而是**可分享的 JSON 契约文件**：整合包作者、服主、工具作者都能改、能合并、能带进整合包。这带来 KubeJS 桥接模式做不到的三件事：

- 不需要写代码、不需要重新编译；
- 契约可以被人审阅、diff、版本管理；
- 同一份契约可以被多个工具消费（IDE 补全、CI 校验、服务端预检）。

一旦承认这一点，格式就**必须**有公开的版本策略与兼容规则——否则第三方产出的文件会互相打架，生态会退化成"每家一份私有格式"。

## 2. 版本与兼容

文件用 `schema` 声明格式版本：

```json
"schema": "uniyaml/contracts@1"
```

- `@1` 是**主版本**。主版本内保证向后兼容：
  - 新版本可以**新增**可选字段与新的 `kind` 值；
  - 已有的字段名、枚举值、合并语义**不会改变**；
  - 读取方必须**忽略**不认识的 `x-` 扩展键，且可以拒绝不认识的标准键（见第 4 节）。
- 破坏性变更（改字段名、改语义、删枚举）必须升主版本 `@2`，且至少保留一个主版本的过渡期。
- 每个文件可以带 `"revision": "1.3"` 之类的自由文本，仅用于人读，不参与判定。

## 2.1 两种格式：JSON 是规范格式，YAML 是作者输入

| 角色 | 格式 | 后缀 |
| --- | --- | --- |
| 规范/分发/缓存/一致性测试 | **JSON**（键按字典序的规范形式） | `.json` |
| 人工编辑（本地修正、钉字段、写注释） | YAML | `.yaml` |

理由：

- **隐式类型**：YAML 会把 `1.21` 解析成浮点、`yes` 解析成布尔。契约里全是版本号，这个坑必然被踩；
- **规范形式**：JSON 有确定的排序规范形式，可以做稳定哈希与签名；YAML 没有；
- **不受信输入**：YAML 的锚点/别名会引入额外语义（尤其和我们自己的合并规则叠加），JSON 没有；
- **工具生态**：registry、包索引、HTTP API 默认都是 JSON。

读取方**必须同时接受**两种输入（YAML 是 JSON 的超集），但只**产出**规范 JSON：

```
yaml/json 输入 → 解析 → 结构校验 → 规范 JSON 输出
```

规范化命令由参考实现提供：

```
uniyaml --normalize contracts.yaml            # 打印规范 JSON
uniyaml --normalize contracts.yaml --out c.json
```

实现要求：版本字段（`minecraft`、`loaderVersion`、`modVersions` 的值）**必须是字符串**；
解析成数字/日期时必须报错并提示加引号，不允许静默转换。

## 3. 文件结构

```json
{
  "schema": "uniyaml/contracts@1",
  "minecraft": "1.21.1",
  "loader": "neoforge",
  "loaderVersion": "21.1.251",
  "modVersions": { "create": "6.0.4" },
  "tier": "community",
  "contracts": [
    {
      "id": "create:crushing",
      "kind": "recipe_type",
      "mod": "create",
      "fields": [
        { "name": "ingredients", "shape": "array", "required": true, "confidence": 0.95 },
        { "name": "processing_time", "shape": "number", "required": false,
          "confidence": 1.0, "pinned": true }
      ]
    }
  ]
}
```

| 字段 | 必填 | 说明 |
| --- | --- | --- |
| `schema` | ✅ | 固定前缀 `uniyaml/contracts@` + 主版本 |
| `minecraft` | ✅ | 精确版本，不接受范围 |
| `loader` | ✅ | `neoforge` / `fabric` / `forge` |
| `loaderVersion` | ❌ | 空串或省略表示不限制；非空时必须精确匹配 |
| `modVersions` | ❌ | mod → 精确版本；用于判断"契约是否过期" |
| `tier` | ❌ | 默认 `auto`；见第 5 节 |
| `contracts` | ✅ | 契约条目数组 |
| `x-*` | ❌ | 厂商扩展，读取方必须忽略 |

契约条目：

| 字段 | 必填 | 说明 |
| --- | --- | --- |
| `id` | ✅ | 全局唯一，`namespace:path` 形式 |
| `kind` | ❌ | 默认 `recipe_type`；可扩展 |
| `mod` | ❌ | 归属 mod；空表示原版或无关 |
| `fields` | ✅ | 字段数组，不允许重名 |

字段：

| 字段 | 必填 | 说明 |
| --- | --- | --- |
| `name` | ✅ | 字段名 |
| `shape` | ✅ | `string` / `number` / `boolean` / `array` / `object` |
| `required` | ❌ | 默认 `false` |
| `confidence` | ❌ | 0–1，默认 0.5；同等级来源冲突时用它择优 |
| `pinned` | ❌ | 人工钉住；低等级来源不得覆盖 |

## 4. 扩展命名空间

任何层级都允许 `x-` 前缀的键，读取方必须**原样忽略**（不得因为不认识而拒绝文件）。厂商可以借此携带私有信息，例如：

```json
"x-tool": { "name": "uniyaml-miner", "version": "0.2.0", "run": "2026-11-14T12:00:00Z" }
```

反过来，**不认识的非 `x-` 标准键必须被拒绝**——这是防止格式悄悄分裂的关键。

## 5. 信任分级

| tier | 含义 | 能否产生"错误"级校验 |
| --- | --- | --- |
| `auto` | 工具自动探测/静态分析 | ❌ 只能警告 |
| `community` | 社区共享契约包 | ✅ |
| `official` | 随模组/整合包分发的官方契约 | ✅ |
| `local` | 本地人工修正 | ✅（最高优先级） |

优先级：`local > official > community > auto`。

## 6. 合并算法（规范性）

按顺序执行，实现必须与此一致：

1. **版本绑定**：`minecraft` 或 `loader` 与运行环境不一致 → 整个文件拒绝；`loaderVersion` 双方非空且不等 → 拒绝。
2. **过期判定**：`modVersions` 中某个 mod 的版本与运行环境不一致 → 整个文件**不参与合并**，列入 `stale`。
3. **字段级择优**：同名字段按 `(tier 等级, confidence)` 降序取第一。
4. **冲突**：
   - 胜者与任一候选在 `shape` 或 `required` 上不同 → 记一条冲突；
   - 胜者等级**高于**败者（或胜者 `pinned`）→ 冲突"按信任解决"；
   - 等级相同 → 该字段标记 `disputed`，其所属契约**失去产生错误的资格**（降为警告）。
5. **契约等级**：取所有胜出字段等级的最大值。
6. **权威性**：`tier != auto` 且没有 `disputed` 字段 → 可产生错误；否则只能警告。

## 7. 规范输出（供工具与测试使用）

工具之间的比对需要一个确定性的序列化形式：

```json
{
  "schema": "uniyaml/contracts@1",
  "environment": { "minecraft": "...", "loader": "...", "loaderVersion": "...", "modVersions": { } },
  "contracts": [
    { "id": "...", "kind": "...", "tier": "local", "authoritative": true,
      "fields": [ { "name": "...", "shape": "...", "required": true, "tier": "...", "disputed": false } ] }
  ],
  "conflicts": [ { "contractId": "...", "field": "...", "winner": "LOCAL", "loser": "AUTO", "resolvedByTrust": true } ],
  "rejected": [ { "file": "...", "reason": "..." } ],
  "stale": [ { "file": "...", "reason": "..." } ]
}
```

- `contracts` 按 `id` 升序，`fields` 按 `name` 升序；
- 数字统一用 JSON number，布尔用 true/false；
- 缩进与空白不参与比较（比较前请做语义归一化）。

## 8. 一致性等级

| 等级 | 要求 |
| --- | --- |
| **L1 读取** | 能解析、校验结构、执行版本绑定与合并，输出规范形式 |
| **L2 生产** | 能生成契约（探测/静态分析），并附带 `x-tool` 溯源 |
| **L3 编辑** | 能安全地修改契约并保持 `pinned` 语义、产生可审阅的 diff |

声明兼容时请注明等级与主版本，例如：`UniYAML 0.1 (L3, contracts@1)`。

一致性用例位于 `spec/conformance/`，每个目录是 `environment.json` + `input/*.json` + `expected.json`（规范输出）。比较必须是**语义比较**（对象键顺序无关），实现通过全部用例即可声明相应等级。

## 9. 变更流程

- 任何格式变更走 RFC：在仓库提交 `docs/rfc/NNNN-title.md`；
- 主版本内只允许"新增可选字段/新增 kind/新增 tier"；
- 弃用字段必须至少保留一个主版本，并在规范里标注 `@deprecated since @1.x`；
- 一致性测试用例（`spec/conformance/`）是规范的一部分：改语义必须同时更新用例。

## 10. 安全

- 契约文件是**纯数据**，读取方不得据此执行代码、反射或加载类；
- 读取方应限制单文件大小与契约数量；
- 未声明 `tier` 的文件按 `auto` 处理，即默认**不具备产生错误的资格**；
- 不要信任 `pinned`：它只影响合并优先级，不构成签名，也不代表来源可信。
