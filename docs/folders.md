# 目录怎么放：阶段由指令决定，目录只做分组

## 一句话

**只有一个脚本根目录**（`config/uniyaml/scripts/`），里面推荐分 `startup/` 和 `server/`；
但**阶段不是目录决定的，是指令决定的**——所以放错目录不会"静默失效"，只会多一条提示。

## 与 KubeJS 的对照

| KubeJS | 我们 | 说明 |
| --- | --- | --- |
| `kubejs/startup_scripts/` | `config/uniyaml/scripts/startup/` | `items:` / `blocks:` 等注册期指令 |
| `kubejs/server_scripts/` | `config/uniyaml/scripts/server/` | 配方、标签、补丁、断言，跟随资源重载 |
| `kubejs/client_scripts/` | **不设** | 模型/语言由内容定义自动生成；客户端行为是行为面，不做 |

推荐结构（目录名只是约定，扫描是递归的）：

```
config/uniyaml/
├── scripts/
│   ├── startup/           # 需要重启：items、blocks
│   │   └── items.yaml
│   └── server/            # 可热重载：recipes、tags、recipes_patch、assert
│       ├── recipes.yaml
│       └── tags.yaml
├── contracts/             # 契约（自动生成 + 手工补充）
├── registry.json          # 注册表快照
├── recipes.json           # 配方快照
└── manifest.json          # 产物清单（自动生成）
```

## 为什么不像 KubeJS 那样用目录决定阶段

KubeJS 的脚本是**程序**，它无法静态判断一段 JS 是注册物品还是改配方，只能靠你把它放进哪个文件夹。
我们的脚本是**数据**，每条指令的阶段是编译期已知的：

| 指令 | 阶段 | 改完要重启吗 |
| --- | --- | --- |
| `items` / `blocks` | 启动期 | 要 |
| `worldgen` | 启动期 | 要，且只影响未生成区块 |
| `recipes` / `recipe_remove` / `recipes_patch` / `loot` | 数据期 | 不要 |
| `tags` / `datapack` / `assert` / `topology` | 数据期 | 不要 |
| `generate` | 跟随它生成的指令 | 看生成物 |
| `on` / `log` / `debug` | 运行期 | 不要 |

因此：

- **放错目录不会失效**：`items:` 放进 `server/` 照样在启动期注册（目录不参与语义）；
- **混在一个文件里会告警**：出现 `UY063`，提示你把启动期指令拆出去，因为"改完 items 再 `/reload`"是无效的；
- `worldgen` 更严格：世界生成注册表在服务器对象构造前就读完了，`/reload` 之后还会报 `UY064`
  （见 [loot-worldgen.md](loot-worldgen.md)）；
- 你仍然可以按 `startup/`、`server/` 分组，纯粹为了人看。

## 迁移 KubeJS 工程

1. `startup_scripts/*.js` 里的**注册**部分 → `scripts/startup/*.yaml` 的 `items` / `blocks`；
2. `server_scripts/*.js` 里的**配方/标签** → `scripts/server/*.yaml`；
3. `client_scripts/*.js` **没有对应物**：模型/语言自动生成；客户端行为请继续留在 KubeJS。

## 边界

- 不做 `client/` 目录：我们没有客户端脚本语义（生成的是资源，不是行为）。
- 不做"目录决定阶段"：那会把静态可判的东西变成约定，放错就静默失效。
- 每次重载会写 `config/uniyaml/phases.json`：`{files: {相对路径: startup|data|runtime|mixed}, counts, mixed}`；
  它与 `manifest.json` 分开，避免阶段信息改变 manifest 的跨加载器字节一致性。
