// KubeJS 侧：行为面继续用 KubeJS，数据面查询走 UniYAML。
// 前提：UniYAML 已安装并至少启动过一次服务端（生成 registry/recipes 快照）。
const Uni = Java.loadClass('com.uniyaml.api.UniYaml')

ServerEvents.recipes(event => {
    // 1) 用我们的标签内容批量改配方（KubeJS 自己也能做，但这里的数据来自快照，离线也可校验）
    Uni.tagItems('c:ingots').forEach(id => {
        console.info(`[uniyaml] ingot: ${id} 产出配方 ${Uni.recipesProducing(id).length} 条`)
    })

    // 2) 用契约判断字段是否必填，避免写错字段名
    if (Uni.isRequired('create:crushing', 'processing_time')) {
        console.info('[uniyaml] create:crushing 需要 processing_time')
    }

    // 3) 删除某物品的全部产出配方（数据面给出的精确 id 列表）
    Uni.recipesProducing('minecraft:torch').forEach(id => event.remove({ id: id }))
})

PlayerEvents.loggedIn(event => {
    console.info(`[uniyaml] ${Uni.summary()}`)
})
