# YAML 方言：YAML 1.2 core

UniYAML 的脚本按 **YAML 1.2 core schema** 解析。它不是 js-yaml 运行时，
但标量语义与 js-yaml 默认行为对齐，避免 YAML 1.1 的意外布尔/八进制。

## 标量规则

| 写法 | 结果 | 说明 |
| --- | --- | --- |
| `true` / `false` | 布尔 | 只有 true/false 及其大小写变体 |
| `yes` / `no` / `on` / `off` | 字符串 | 不再被当成布尔 |
| `012` | 数字 12 | 十进制，不按八进制 |
| `0o12` | 数字 10 | 八进制必须带 `0o` |
| `0x10` | 数字 16 | 十六进制 |
| `~` / `null` / 空 | null | 与 1.2 core 一致 |
| `2024-01-01` | 时间戳 | 保留 js-yaml 默认 schema 的时间戳行为 |

## 结构规则

- 锚点/别名、`<<` 合并键继续支持；
- 重复键仍然报 `UY008`，并指向重复的键；
- 文件头 UTF-8 BOM 会被去掉（Windows 记事本场景）。

## 为什么不用 js-yaml

实测 js-yaml 4 需要额外 JS 引擎（Nashorn/GraalJS），并且没有可用的 AST 位置信息，
会牺牲诊断的行列精度；解析耗时也更高。语义对齐用 SnakeYAML 的 YAML 1.2
Resolver 完成，不引入 JS 运行时。

## 自检

```powershell
.\gradlew.bat build --offline
.\tools\lint.ps1 --yaml12-check
```

覆盖：`yes`/`on` 字符串、`012` 十进制、`0o12`/`0x10`、布尔、合并键、重复键。
