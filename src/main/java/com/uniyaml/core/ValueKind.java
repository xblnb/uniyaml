package com.uniyaml.core;

/** 指令的值形状。校验、Schema 生成、文档都从这里派生，避免三处各写一遍。 */
public enum ValueKind {
    STRING("字符串"),
    STRING_OR_STRING_LIST("字符串或字符串列表"),
    INT("整数"),
    FLOAT("小数"),
    BOOL("布尔值"),
    ENUM("枚举"),
    LIST("列表"),
    MAP("映射"),
    /** 配方映射：键是配方 id，值是配方体。由 {@link com.uniyaml.core.recipe.RecipeValidator} 专门处理。 */
    RECIPES("配方映射"),
    /** 数据包路径映射：键是 data/ 或 assets/ 下的路径，值是任意 JSON（YAML 写法）。 */
    DATAPACK("数据包路径映射"),
    ADVANCEMENT("进度/成就映射"),
    /** 物品定义：键是物品 id，值是 model/texture/lang/tags 等。 */
    ITEMS("物品映射"),
    /** 方块定义：键是方块 id，值是 model/texture/lang/tags 等。 */
    BLOCKS("方块映射"),
    /** 事件绑定：event + when + do，由 {@link com.uniyaml.core.event.EventCompiler} 处理。 */
    EVENT("事件绑定"),
    /** 配方移除过滤：列表形式，解析见 {@link com.uniyaml.core.recipe.RecipeFilterParser}。 */
    RECIPE_FILTERS("配方过滤列表"),
    /** 配方批量改写（replace_input / replace_output）。 */
    PATCHES("配方补丁列表"),
    /** 标签编辑：按注册表类型分组。 */
    TAGS("标签定义"),
    /** 拓扑分析例外配置，解析见 {@link com.uniyaml.core.topology.TopologyParser}。 */
    TOPOLOGY("拓扑例外配置"),
    /** 战利品表：键是表 id，值是 drops 简写或 table 完整表。 */
    LOOT("战利品表映射"),
    /** 世界生成：键是特征 id，值是 ore 配置（configured/placed/biome_modifier 一次生成）。 */
    WORLDGEN("世界生成映射"),
    /** 断言列表，解析见 {@link com.uniyaml.core.assertion.Assertion}。 */
    ASSERT("断言列表"),
    /** 生成器：按数据源批量展开，只做 ${变量} 替换。 */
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
