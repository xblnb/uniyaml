package com.uniyaml.core.recipe;

import java.util.List;

/** One field of a recipe type. */
public record RecipeField(String name, RecipeKind kind, boolean required, List<String> enumValues, String doc) {

    public static RecipeField required(String name, RecipeKind kind, String doc) {
        return new RecipeField(name, kind, true, List.of(), com.uniyaml.core.Docs.tr(doc));
    }

    public static RecipeField optional(String name, RecipeKind kind, String doc) {
        return new RecipeField(name, kind, false, List.of(), com.uniyaml.core.Docs.tr(doc));
    }

    public static RecipeField enumField(String name, boolean required, List<String> values, String doc) {
        return new RecipeField(name, RecipeKind.ENUM, required, List.copyOf(values), com.uniyaml.core.Docs.tr(doc));
    }
}
