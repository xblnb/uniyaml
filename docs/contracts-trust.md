# 契约信任：为什么 codec 实测通过，契约却缺字段

## 结论

这次不是 codec 说谎，也不是 `processing_time` 探不出来。

`auto-create-crushing.json` 里确实有：

- `processing_time`
- `results[].count`
- `results[].chance`
- `x-example`

问题出在**启动顺序**：

1. 初始资源重载先触发 `ScriptReloadListener`；
2. 脚本用**上一轮留下的旧契约**校验，于是报 `UY038` / `UY048`；
3. `ServerStartedEvent` 之后才跑 `ContractProbeRunner`，写出新契约；
4. 这时如果不再加载脚本，编辑器/日志看到的就是旧结论。

所以“codec 实测通过”和“契约缺字段”可以同时为真：  
**实测生成的是新契约，校验用的是旧契约。**

## 已修

- `ContractProbeRunner` 现在返回是否刷新了契约；
- `ServerStartedEvent` 中**先探针，再加载脚本**；
- 如果脚本已经加载过，探针刷新后强制再加载一次，确保最终生效的是新契约；
- 契约里新增 `x-observed-fields`，记录探针在真实配方里实际观察到的字段。
  - 以后可以直接对比 `fields` 和 `x-observed-fields`，发现“观察到了但契约没收录”的字段。

提交：`e2efcf8`。

## 为什么其他 mod 也可能遇到

这是**系统性问题**，不是 Create 特例：

| 原因 | 是否跨 mod | 说明 |
| --- | --- | --- |
| 启动顺序 / 旧契约 | 是 | 所有类型都受影响；已修 |
| 候选字段来自真实样本 | 是 | 某个字段在所有已加载配方里都没出现，探针不会凭空知道名字 |
| codec 对未知字段宽松 | 部分 mod | 有些 codec 忽略未知字段，探针会把候选误判为“接受” |
| 嵌套字段 / 条件字段 | 部分 mod | 只探顶层和已观察到的数组元素键，深层结构未必完整 |
| 样本被过滤 | 是 | 本模组 `uniyaml` 命名空间被跳过；条件配方、生成配方可能不在样本里 |
| 编辑器缓存 | 是 | 服务端写契约后，LSP 需要按 mtime 重新加载 |

## 信任模型应该怎么定

`x-verified: true` 现在的含义只是：

> codec 接受了一个探测样例。

它**不等于**“这是完整 schema”。

更准确的表述：

- `fields`：探针实际确认存在的字段；
- `x-observed-fields`：真实配方里观察到的字段；
- `x-element-keys`：数组元素上观察到的键；
- `x-notes`：探针失败的说明；
- `x-verified`：样例通过 codec。

因此：

- 契约可以用于**补全、字段名检查、必填检查**；
- 不能把“契约里没有”直接当成“游戏一定不认”；
- `UY038`（未知字段被忽略）必须是 **warning**，不能升级成 error；
- 对没有 `x-verified` 或 `x-notes` 非空的类型，要降低提示等级。

## 已落地：契约分级真的生效了

上面的规则原先只是文档，现在写进代码：

| 落点 | 行为 |
| --- | --- |
| `ContractLibrary.Entry.reliable()` | `tier=auto` 的契约只有在 `x-verified: true` **且** `x-notes` 为空时才算数；`local` / `official` / `community` 手写契约直接算数 |
| `RecipeValidator` | 不可靠契约只用于补全：不产出 `UY038`（字段不存在）、`UY048`（元素键不允许）、`UY039`（形状不符），字段原样透传 |
| `ContractLibrary.Entry.coverage()` | “契约 4 字段（真实样本观察 5 字段）· 未验证” |
| LSP Hover / 补全列表 | 类型卡片显示覆盖度；未验证标注 ⚠ 与探针留下的 note；列出“观察到但没收录”的字段 |
| `--contracts-report` | 发布前/CI 检查点：可靠 / 不可靠数量 + 未收录字段清单；**已验证契约漏字段**才退出 1（那说明探针结论自相矛盾） |

实测（`runs/server`，63 模组、216 份契约）：

```
可靠 203 / 不可靠 13；有未收录字段的类型 9 个（其中已验证 0 个）
  [不可靠] create:pressing        契约 2 字段（真实样本观察 4 字段） · 未验证
  [未收录] mekanism:sawing        不可靠契约 观察到: main_output, secondary_chance, secondary_output
```

`create:pressing` 正是“探针半路放弃”的典型：它对 `tag` 找不到合法取值就停了，
所以 `processing_time` 没进 `fields`。这种契约现在**不会**再对 `processing_time`
报 `UY038`，也不会对 `results[].count` 报 `UY048`；同一个文档里换成 `create:crushing`
（已验证契约）写错字段，仍然照报——分级是按类型判定的，不是全局关掉。

`neoforge:conditions` 与 `type` 不算“未收录”：前者是加载器条件包装，校验时本来就原样透传。

## 四项待补的现状

1. **干净首启验证（已完成）**：真机启动一次 63 模组服务端，首轮脚本加载日志里
   没有 `UY038` / `UY048`；离线等价验证是
   `.\tools\lint.ps1 --contracts-dir runs\server\config\uniyaml\contracts <脚本>` → 0 警告。
2. **发布前自检（部分落地）**：`--contracts-report` 覆盖“字段漏收 / 契约不可靠”这类
   退化；codec 复验仍然靠重跑 `/uniyaml probe all`（探针只在样例被接受时写
   `x-verified: true`，所以重跑本身就是复验）。
3. **LSP 刷新（已完成）**：契约目录改用“目录 + 文件数 + 最新 mtime”的签名，
   `/uniyaml probe all` 覆盖写已有文件也能被发现；客户端监听
   `config/uniyaml/**` 并发送 `workspace/didChangeWatchedFiles`，
   服务端收到后重读快照并重新诊断全工作区。
   回归：`node tools/lsp-refresh-check.js`（含“原地重写不改目录 mtime”的场景）。
4. **覆盖度 UI（已完成）**：Hover / 补全列表 / 报告三处都显示“契约 N 字段（观察 M 字段）”。

## 一句话

**这次的根因是“旧契约先于新探针被使用”，不是 codec 不可信。**  
但“codec 接受样例”只能证明样例合法，不能证明 schema 完整；契约必须明确标注覆盖范围，才不会制造信任危机。

## 方案 B：开发期预生成（当前采用）

契约生成不再属于服务端启动流程。

### 生成流程

1. 启动一次服务端；
2. 控制台执行：

   ```text
   /uniyaml probe all
   ```

3. 探针写出 `config/uniyaml/contracts/auto-*.json`；
4. 命令内部重载脚本；
5. 停止服务端；
6. 把 `contracts/` 作为发布产物一起打包。

### 启动流程

- 启动时**不再自动探针**；
- 只加载已有 contracts；
- 没有 contracts 时进入 lenient，不用“没契约”制造字段错误；
- 需要更新契约时，显式执行 `/uniyaml probe all`。

### 为什么这样更稳

- 没有“旧契约 → 新探针 → 再 reload”的竞态；
- 契约是**构建产物**，不是运行时副作用；
- 和 ProbeJS 的 `/probejs` 显式 dump 一致；
- CI 可以检查 contracts 是否随 mod 版本更新。

### 验证命令

```text
/uniyaml probe all
/uniyaml reload
/uniyaml errors
```

`/uniyaml errors` 里不应再出现 `UY038` / `UY048`（除非契约确实过期）。