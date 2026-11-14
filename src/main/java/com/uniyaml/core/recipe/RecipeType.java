package com.uniyaml.core.recipe;

import java.util.List;

/**
 * 一个配方类型的契约。
 *
 * @param id    序列化 id，例如 {@code minecraft:crafting_shaped}
 * @param fields 字段表
 * @param known  是否来自内置的原版基线；未收录的类型会原样透传并给警告
 */
public record RecipeType(String id, List<RecipeField> fields, boolean known) {

    public static RecipeType vanilla(String id, RecipeField... fields) {
        return new RecipeType(id, List.of(fields), true);
    }

    public static RecipeType unknown(String id) {
        return new RecipeType(id, List.of(), false);
    }

    public List<String> fieldNames() {
        return fields.stream().map(RecipeField::name).toList();
    }
}
