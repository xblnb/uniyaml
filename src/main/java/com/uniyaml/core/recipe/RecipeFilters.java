package com.uniyaml.core.recipe;

import java.util.List;

/** Parsed recipe filters. */
public final class RecipeFilters {

    public static final RecipeFilters INSTANCE = new RecipeFilters();

    private volatile List<RecipeFilter> filters = List.of();

    private RecipeFilters() {
    }

    public List<RecipeFilter> get() {
        return filters;
    }

    public void set(List<RecipeFilter> filters) {
        this.filters = List.copyOf(filters);
    }

    public boolean isEmpty() {
        return filters.isEmpty();
    }

    public String signature() {
        StringBuilder text = new StringBuilder();
        for (RecipeFilter filter : filters) {
            text.append(filter.signature()).append(';');
        }
        return text.toString();
    }
}
