package com.uniyaml.core.recipe;

import java.util.LinkedHashMap;
import java.util.Map;

import com.uniyaml.core.SourceSpan;

/** Span lookup for recipe fields. */
public final class RecipeSpans {

    public static final RecipeSpans INSTANCE = new RecipeSpans();

    private final Map<String, SourceSpan> spans = java.util.Collections.synchronizedMap(new LinkedHashMap<>());

    private RecipeSpans() {
    }

    public void put(String id, SourceSpan span) {
        spans.put(id, span);
    }

    public SourceSpan get(String id) {
        return spans.get(id);
    }

    public void clear() {
        spans.clear();
    }
}
