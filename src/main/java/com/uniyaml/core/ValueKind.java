package com.uniyaml.core;

/** Kind of value a directive or field accepts. */
public enum ValueKind {
    STRING("字符串"),
    STRING_OR_STRING_LIST("字符串或字符串列表"),
    INT("整数"),
    FLOAT("小数"),
    BOOL("布尔值"),
    ENUM("枚举"),
    LIST("列表"),
    MAP("映射"),
    RECIPES("配方映射"),
    DATAPACK("数据包路径映射"),
    ADVANCEMENT("进度/成就映射"),
    ITEMS("物品映射"),
    BLOCKS("方块映射"),
    EVENT("事件绑定"),
    RECIPE_FILTERS("配方过滤列表"),
    PATCHES("配方补丁列表"),
    TAGS("标签定义"),
    TOPOLOGY("拓扑例外配置"),
    LOOT("战利品表映射"),
    WORLDGEN("世界生成映射"),
    STRUCTURES("多方块结构定义"),
    STRUCTURE_PATCHES("多方块结构补丁列表"),
    ITEM_PATCHES("现有物品补丁映射"),
    BLOCK_PATCHES("现有方块补丁映射"),
    ENTITY_ATTRIBUTES("实体属性映射"),
    ASSERT("断言列表"),
    GENERATE("生成器列表"),
    ANY("任意值");

    private final String label;

    ValueKind(String label) {
        this.label = label;
    }

    public String label() {
        return com.uniyaml.core.Docs.tr(label);
    }
}
