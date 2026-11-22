package com.uniyaml.core.recipe;

import java.util.List;

/** Read-only view of a recipe. */
public interface RecipeView {

    String id();

    String type();

    List<String> outputs();

    List<String> inputs();
}
