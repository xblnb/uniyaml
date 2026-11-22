package com.uniyaml.core.recipe;

/** Kind of a recipe field value. */
public enum RecipeKind {
    STRING("字符串"),
    INT("整数"),
    FLOAT("小数"),
    BOOL("布尔值"),
    ENUM("枚举"),
    INGREDIENT("原料"),
    INGREDIENT_LIST("原料列表"),
    ITEM_STACK("物品堆"),
    KEY_MAP("字符到原料的映射"),
    PATTERN("图案");

    private final String label;

    RecipeKind(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
