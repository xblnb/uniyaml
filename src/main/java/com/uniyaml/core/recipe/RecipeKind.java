package com.uniyaml.core.recipe;

/** 配方字段的值形状。和 {@link com.uniyaml.core.ValueKind} 分开，是因为这里全是领域类型。 */
public enum RecipeKind {
    STRING("字符串"),
    INT("整数"),
    FLOAT("小数"),
    BOOL("布尔值"),
    ENUM("枚举"),
    /** 单个原料：{@code "minecraft:stick"}、{@code "#minecraft:planks"}、{@code {item: ...}}、{@code {tag: ...}}、或数组。 */
    INGREDIENT("原料"),
    /** 原料数组：{@code crafting_shapeless} 的 ingredients。 */
    INGREDIENT_LIST("原料列表"),
    /** 产物：{@code "minecraft:stick"} 或 {@code {item: ..., count: 2}}。 */
    ITEM_STACK("物品堆"),
    /** 形状配方里的 key：字符 -> 原料。 */
    KEY_MAP("字符到原料的映射"),
    /** 形状配方的 pattern：1~3 行、每行 1~3 个字符。 */
    PATTERN("图案");

    private final String label;

    RecipeKind(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
