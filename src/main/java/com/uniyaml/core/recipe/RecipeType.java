package com.uniyaml.core.recipe;

import java.util.List;

/** One recipe type with its fields. */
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
