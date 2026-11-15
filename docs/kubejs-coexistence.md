# 与 KubeJS 共存：它管行为，我们管数据

结论先说：**不抢 KubeJS 的行为面，把数据面做成它能调用的能力。**

行为面（事件回调、任意 Java 调用、动态注册逻辑）KubeJS 已经做得很好，而我们的
三线约束决定了不会去做；反过来，KubeJS 拿不到的东西我们都有：

| 能力 | KubeJS | UniYAML |
| --- | --- | --- |
| 运行时行为、任意逻辑 | ✅ | ❌ 不做 |
| 注册表快照（离线） | ❌ | ✅ |
| 标签内容（离线展开） | ❌ 需运行时 | ✅ `tagItems()` |
| 配方契约（字段/嵌套形状） | ❌ | ✅ `contractFields()` |
| 配方图（谁产出/谁消耗） | ❌ | ✅ `recipesProducing()` |
| 编译期行列号诊断 | 运行时才报错 | ✅ |
| 删除影响预演 | ❌ | ✅ |

## 三种共存方式

### 1. 数据包层面（零代码）

我们的产物就是标准数据包，KubeJS 的事件能直接作用于它：

```js
// KubeJS 可以删除/修改 UniYAML 生成的配方
ServerEvents.recipes(event => {
    event.remove({ id: 'uniyaml:crush_gold' })
})
```

### 2. Java API（KubeJS 调我们的数据面）

```js
const Uni = Java.loadClass('com.uniyaml.api.UniYaml')

Uni.tagItems('c:ingots')                 // 标签内容（离线快照）
Uni.recipesProducing('minecraft:torch')  // 产出它的配方 id
Uni.contractFields('create:crushing')    // 契约字段
Uni.isRequired('create:crushing', 'processing_time')
Uni.summary()                            // 一行摘要，便于打日志
```

完整示例：[examples/kubejs/coexist.js](../examples/kubejs/coexist.js)。

全部是**只读查询**：不注册、不改数据、不执行代码，因此不会破坏 KubeJS 的模型，
也不会引入新的安全面。

### 3. 诊断互补

- KubeJS 脚本报错发生在运行时（往往进游戏才知道）；
- UniYAML 在**写的时候**就给出字段、引用、拓扑、断言问题；
- 两者可以同时装：KubeJS 负责"做什么"，UniYAML 负责"数据对不对、影响是什么"。

## 边界（必须说清楚）

1. **KubeJS 运行时生成的配方，我们看不到**（它们不在数据包里）。所以
   `recipes_patch` / `recipe_remove` 只作用于数据包配方；KubeJS 动态配方请在 KubeJS 侧处理。
2. **我们的配方对 KubeJS 可见**（先加载数据包，KubeJS 事件在其上执行），KubeJS 可以删改。
3. **不提供 KubeJS 事件桥**：我们不会把事件转发给 KubeJS，也不接管它的调度。
4. **API 只读**：没有 `registerItem` 之类的写接口——那会变成第二套注册系统。

## 为什么这条路是对的

- KubeJS 1.21+ 不再支持 Forge/Fabric 双端，而我们的数据面**天然双端**；
- 整合包作者的真实分工是"数据用 YAML、行为用 JS"，我们让这两件事各归其位；
- 契约、拓扑、断言这些能力，KubeJS 侧没有等价物，也不该由它来做。
