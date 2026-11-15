# 一致性语料：同样的脚本，命令行与真机日志应给出同样的诊断

用于验证"编译器报错 == 游戏内报错"。四个文件各自负责一类判定：

| 文件 | 期望 |
| --- | --- |
| `declared.yaml` | 自己声明的物品/标签被引用 → **不报** UY040/UY041；只报 UY063（启动期+数据期混写） |
| `bad.yaml` | `minecraft:ston` → UY040（位置在值上）；缺 `result` → UY003 |
| `cycle.yaml` | 新增 stone→cobblestone，与基线 smelting 成环 → UY043（挂在配方行） |
| `readd.yaml` | 删 `minecraft:torch` 但又有新配方产出 → **不报** UY042 |

## 跑法

1. 把本目录复制到 `config/uniyaml/scripts/parity/`（先清空其它脚本，避免干扰）；
2. 启动一次服务端，等 `Done`；
3. 从 `logs/latest.log` 抓 `UniYAML: UY0xx` 及其后的 `--> 文件:行:列`；
4. 对同一目录执行 `.\tools\lint.ps1 config\uniyaml\scripts`（快照自动加载）；
5. 两步的 **码 + 文件:行:列** 应当逐条相同。

2026-11-15 实测（NeoForge 21.1.251，无 Create）：

```
UY040 bad.yaml:4:19      UY003 bad.yaml:7:5
UY043 cycle.yaml:2:3     UY063 declared.yaml:1:1
```

注意：拓扑基于 `recipes.json` 基线，基线会在服务端启动时刷新，所以 UY043 是
"相对上一次运行"的结论——第二次启动同一批脚本时它会消失（和 git diff 同理）。
