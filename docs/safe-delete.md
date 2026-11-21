# 安全删除与影响分析

## 交互

### CodeLens

配方声明上方有两个 lens：

- `查看配方 JSON`
- `安全删除…`

点击“安全删除…”或按 `Ctrl+Alt+Shift+D`：

1. 光标所在配方做**删除前影响分析**；
2. 弹出原生 QuickPick：
   - `仍然删除`
   - `查看完整影响`
   - `取消`
3. 选择“仍然删除”才通过 `WorkspaceEdit` 删除；可一次 Undo。
4. 选择“查看完整影响”打开只读 Markdown 报告（Beside）。

### 影响报告

报告包含：

- 分析范围（配方层）；
- 基线配方数 / 当前文档配方数；
- 失去唯一配方来源的产出；
- 仍有其他配方来源的产出及示例；
- 明确声明“不含战利品表/交易/世界生成”。

## 语义

- 只分析**配方层**；
- “失去唯一配方来源”不等于“不可获得”；
- 不把运行时/其他来源算进来，避免误报；
- 只在显式命令下分析，不给每个配方挂 diagnostic。

## 协议

服务端自定义请求：

```json
{
  "method": "uniyaml/impact",
  "params": {
    "textDocument": { "uri": "file:///..." },
    "position": { "line": 1, "character": 2 }
  }
}
```

返回：

```json
{
  "id": "uniyaml:x",
  "kind": "recipe",
  "counts": { "onlySource": 1, "stillAvailable": 0 },
  "onlySource": [ { "item": "minecraft:gravel" } ],
  "stillAvailable": [],
  "analysisScope": "配方层",
  "deleteRange": {
    "start": { "line": 1, "character": 0 },
    "end": { "line": 10, "character": 1 }
  }
}
```

客户端用返回的 `deleteRange` 构造 `WorkspaceEdit`；服务端不直接写文件。

## 当前范围

- 只支持 `recipes:` 下的配方声明；
- 数据来自 `recipes.json` 基线 + 当前文档生成的配方；
- 未接入战利品表、附魔、生物属性；
- 未做“添加白名单并删除”的合并编辑（下一步）。

## 测试

```powershell
.\tools\five-minute.ps1
```

手工验证：

1. 打开 `demo/instance/config/uniyaml/scripts/impact_demo.yaml`；
2. 光标放在配方 id 上；
3. `Ctrl+Alt+Shift+D`；\n4. `Ctrl+Alt+Shift+I` 直接打开当前配方的影响报告；
4. QuickPick 显示影响数量；
5. “查看完整影响”检查报告（或 `Ctrl+Alt+Shift+I`）；
6. “仍然删除”后确认配方块被完整删除。
