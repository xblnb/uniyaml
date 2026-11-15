package com.uniyaml.core.recipe;

import java.util.LinkedHashMap;
import java.util.Map;

import com.uniyaml.core.SourceSpan;

/**
 * 配方 id → 它在 YAML 里的位置。
 *
 * <p>拓扑分析拿到的只是"配方 id / 输入输出"，要到编辑器里把红线下在具体那条配方上，
 * 就需要这层映射。编译时顺手登记，分析时按 id 取回。</p>
 */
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
