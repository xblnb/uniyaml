package com.uniyaml.core.topology;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.uniyaml.core.contract.ContractValidator;
import com.uniyaml.core.recipe.RecipeGraph;

/** 基线配方表（上一次服务端运行导出的 {@code recipes.json}）。 */
public final class TopologyBaseline {

    public static final TopologyBaseline INSTANCE = new TopologyBaseline();

    private volatile List<RecipeGraph.Entry> entries = List.of();
    private volatile Map<String, String> jsonById = Map.of();
    private volatile Map<String, String> typeById = Map.of();
    private volatile boolean loaded;

    private TopologyBaseline() {
    }

    public boolean loaded() {
        return loaded;
    }

    public List<RecipeGraph.Entry> entries() {
        return entries;
    }

    public void load(Path file) {
        if (file == null || !Files.isRegularFile(file)) {
            return;
        }
        try {
            Object root = ContractValidator.read(Files.readString(file, StandardCharsets.UTF_8));
            if (!(root instanceof Map<?, ?> map) || !(map.get("recipes") instanceof List<?> list)) {
                return;
            }
            List<RecipeGraph.Entry> parsed = new ArrayList<>();
            Map<String, String> json = new java.util.LinkedHashMap<>();
            Map<String, String> types = new java.util.LinkedHashMap<>();
            for (Object item : list) {
                if (!(item instanceof Map<?, ?> recipe)) {
                    continue;
                }
                String recipeId = String.valueOf(recipe.get("id"));
                if (recipe.get("jsonText") instanceof String text) {
                    json.put(recipeId, text);
                }
                types.put(recipeId, String.valueOf(recipe.get("type")));
                parsed.add(new RecipeGraph.Entry(
                        recipeId,
                        String.valueOf(recipe.get("type")),
                        strings(recipe.get("inputs")),
                        strings(recipe.get("outputs")),
                        Boolean.TRUE.equals(recipe.get("tagged"))));
            }
            this.entries = List.copyOf(parsed);
            this.jsonById = Map.copyOf(json);
            this.typeById = Map.copyOf(types);
            this.loaded = true;
        } catch (Exception ignored) {
            // 基线读失败就当没有，分析功能自动降级
        }
    }

    /** 该配方的原始 JSON（服务端导出的 jsonText）。 */
    public String json(String id) {
        return jsonById.get(id);
    }

    /** 该配方的类型（jsonText 里不含 type，需要从条目上取）。 */
    public String type(String id) {
        return typeById.get(id);
    }

    public void restore(List<RecipeGraph.Entry> entries) {
        this.entries = List.copyOf(entries);
        this.jsonById = Map.of();
        this.typeById = Map.of();
        this.loaded = true;
    }

    private static List<String> strings(Object value) {
        List<String> result = new ArrayList<>();
        if (value instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof String text) {
                    result.add(text);
                }
            }
        }
        return result;
    }
}
