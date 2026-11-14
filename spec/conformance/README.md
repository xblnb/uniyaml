# 一致性用例（conformance）

任何实现（不限于 UniYAML 本体）都可以用这批用例自证兼容。

## 目录结构

```
case-01-merge/
  environment.json       运行环境（mc / loader / loaderVersion / modVersions）
  input/*.json           契约文件（按文件名排序合并）
  expected.json          合并结果的规范输出（规范第 7 节）
```

## 运行

```powershell
.\tools\lint.ps1 --conformance           # 跑全部用例
.\tools\lint.ps1 --conformance-write     # 维护者用：重新生成 expected.json
```

比较是**语义比较**：对象键顺序、空白、数字写法都不参与（`JsonEquality`），所以其他语言实现只要输出语义一致即可。

## 用例覆盖

| 用例 | 覆盖条款 |
| --- | --- |
| `case-01-merge` | 字段级合并、信任优先级、pinned、按信任解决冲突 |
| `case-02-version-binding` | mc 不匹配拒绝、mod 版本过期排除 |
| `case-03-tier-conflict` | 同级冲突 → 争议 → 契约降为 B（`authoritative=false`） |

## 新增用例

1. 建目录 `case-NN-<主题>/`；
2. 写 `environment.json` 与 `input/*.json`；
3. 用 `--conformance-write` 生成 `expected.json`，**人工核对**它符合规范第 6/7 节；
4. 用 `--conformance` 确认通过，并故意改坏一次 expected 确认会失败（防止用例变成空转）。
