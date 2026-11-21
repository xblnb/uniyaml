# 社区整合包测试集

这是一套用于 UniYAML 运行测试的“社区常见魔改”样例，目标是覆盖整合包作者最常改的内容，而不是只测单个指令。

## 规模

共 **265 处**：

| 文件 | 数量 | 内容 |
| --- | ---: | --- |
| `community-01-recipes.yaml` | 80 | 熔炼、高炉、有序/无序合成、Create 粉碎/研磨/压板/混合、切石 |
| `community-02-recipe-edits.yaml` | 20 | 删除基础配方 + `recipes_patch` 批量替换输入 |
| `community-03-loot.yaml` | 35 | 方块掉落、宝箱池、`loot.modify` 追加/替换 |
| `community-04-items.yaml` | 30 | 食物、工具、属性饰品 |
| `community-05-blocks.yaml` | 15 | 装饰方块与世界生成目标 |
| `community-06-enchantments.yaml` | 20 | 1.21 数据包附魔 |
| `community-07-entity-loot.yaml` | 20 | 僵尸/骷髅/末影人/监守者等实体掉落 |
| `community-08-datapack.yaml` | 25 | 进度、物品标签、谓词、伤害类型 |
| `community-09-tags.yaml` | 10 | 材料统一标签 |
| `community-10-worldgen.yaml` | 10 | 矿石世界生成 |

> 265 是“条目数”，不是文件数。配方/战利品/物品/方块/附魔/实体掉落/数据包/标签/世界生成均有覆盖。

## 测试环境

基础包：`runs/server`，已有 53 个模组。  
新增社区模组：

- [TaCZ] Timeless and Classics Zero
- SlashBlade: Resharped
- JEI
- Xaero's Minimap
- Xaero's World Map
- FTB Quests
- FTB Library
- FTB Teams
- 依赖：playerAnimator、MezzConfig、Open Parties and Claims

下载脚本：`tools/fetch-common-mods.ps1`。

模组 jar 不提交到仓库；脚本从 Modrinth / FTB Maven 获取。

## 使用

```powershell
# 生成/刷新 265 处魔改到 runs/server
node tools\generate-community-test.js

# 只校验语法和引用
$files = Get-ChildItem runs\server\config\uniyaml\scripts\community-*.yaml | ForEach-Object FullName
.\tools\lint.ps1 @files
```

启动服务端：

```powershell
.\gradlew.bat runServer --offline --console=plain
```

## 设计说明

- 配方使用 1.21.1 已有 id，避免把“新物品还没重启”误判成拼写错误；
- 战利品优先走 `loot:` 简写，复杂表才用 `table:`；
- 实体掉落走 `loot.modify`，不覆盖原版表；
- 附魔走 `datapack:`，因为 1.21 附魔是数据驱动；
- `community-02` 故意删除基础配方，会触发 `UY042`/`UY043`；这是安全修改/影响分析的测试素材，不是错误。

## 本次运行结果

- 测试环境：`runs/server`，63 个模组；
- TaCZ、SlashBlade、JEI、Xaero、FTB Quests/Library/Teams 均进入 Mod List；
- FTB Quests 需要 FTB Library `2101.1.40+`，已按此版本固定；
- 服务端成功启动：

  ```text
  [Server thread/INFO] [minecraft/DedicatedServer]: Done (1.870s)!
  ```

- 265 处脚本全部加载；
- 自定义物品/方块使用 `uniyaml:` 命名空间后成功注册（如 `uniyaml:community_food_01`）。

### 测试发现的告警

这些是测试结果，不是启动失败：

- `UY048` / `UY038`：Create 配方契约未包含 `processing_time`，且 result 元素契约只列 `id`，测试脚本使用 `count` 时被提示；说明契约需要补全；
- `UY056`：部分 `recipes_patch` 没有匹配到目标，属于故意构造的“无效补丁”样例；
- `UY042` / `UY043`：删除基础配方、增加配方形成的拓扑影响，是安全修改/影响分析的测试素材。