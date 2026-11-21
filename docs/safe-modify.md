# 安全修改

删除不再单独提供。删除一条配方也是修改，所以统一走“安全修改”。

## 交互

- 配方 CodeLens：`安全修改…`
- 命令：`UniYAML: 安全修改（检查未保存改动）`
- 快捷键：`Ctrl+Alt+Shift+M`

流程：

1. 读取该文件上次保存的文本；
2. 与当前未保存文本比较；
3. 服务端 `uniyaml/modifyImpact` 计算：
   - `lostSources`：修改后失去唯一配方来源的物品；
   - `gainedSources`：修改后新增来源的物品；
4. 打开安全修改面板；
5. `应用修改` 保存文档，`取消` 不改文件，`查看差异` 打开 diff。

## 面板文本

```text
! 安全修改

修改后，1 个物品失去唯一配方来源。
分析范围：配方层 · 基线配方 14656 条

失去唯一配方来源（1）
! uniyaml:old_dust    修改前：uniyaml:m1

新增来源（1）
✓ uniyaml:new_dust    新增：uniyaml:m1

仅分析配方层来源，不含战利品/交易/世界生成。

[查看差异] [取消] [应用修改]
```

## 边界

- 当前只分析配方层；
- 只对“未保存修改”做预览，因此应在保存前执行；
- 删除配方时，把整段删掉再执行 `Ctrl+Alt+Shift+M`，`lostSources` 会列出受影响物品；
- 不自动改 `topology.allowed_orphans`；
- 没有未保存修改时，只给一条状态信息，不打开面板。

## 协议

```json
{
  "method": "uniyaml/modifyImpact",
  "params": {
    "textDocument": { "uri": "file:///..." },
    "originalText": "..."
  }
}
```

返回：

```json
{
  "kind": "modification",
  "lostSources": [{ "item": "uniyaml:old_dust", "before": ["uniyaml:m1"] }],
  "gainedSources": [{ "item": "uniyaml:new_dust", "after": ["uniyaml:m1"] }],
  "counts": { "lost": 1, "gained": 1 },
  "analysisScope": "配方层"
}
```
