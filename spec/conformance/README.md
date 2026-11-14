# 一致性测试（conformance）

本目录用于放 UniYAML 契约格式的**跨实现一致性用例**。当前 v1 草案阶段，用例暂时放在仓库的示例目录，由 `--contracts` 自检统一驱动：

| 角色 | 位置 |
| --- | --- |
| 合法输入 | `examples/contracts/*.json` |
| 非法输入（结构校验） | `examples/contracts-invalid/*.json` |
| 运行器 | `.\tools\lint.ps1 --contracts` |
| 期望行为 | 见下 |

## 当前用例覆盖的规范性条款

| 条款 | 用例 |
| --- | --- |
| 版本绑定（mc/loader 不一致拒绝） | `rejected-old-mc.json` |
| 过期判定（mod 版本不一致排除） | `stale-create-6.0.0.json` |
| 字段级合并与信任优先级 | `auto.json` / `community.json` / `local.json` |
| 同级冲突 → 争议 → 降级为 B | `auto.json` vs `auto-2.json` |
| 人工钉住字段不被低等级覆盖 | `local.json` 的 `pinned` 字段 |
| 结构校验（未知键、id 格式、重名、枚举） | `contracts-invalid/bad.json` |

## 新增用例的约定

1. 一个用例 = 一个目录，含 `input/*.json` 与 `environment.json`；
2. 期望结果用**规范输出**（规范第 7 节）表示，字段与契约按名称升序；
3. 用例必须能在不依赖 UniYAML 本体的前提下复现——第三方实现只要遵循规范就应得到相同结果。

> 目前仍由代码内的断言驱动；等 v1 定稿前会把断言数据化到本目录，并提供独立的 `--conformance` 运行器。
