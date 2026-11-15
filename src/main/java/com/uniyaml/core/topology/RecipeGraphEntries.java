package com.uniyaml.core.topology;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.uniyaml.core.contract.ContractValidator;
import com.uniyaml.core.recipe.RecipeGraph;

/** 从"数据包路径 -> JSON"里提取配方图条目（我们生成的配方）。 */
public final class RecipeGraphEntries {

    private static final Set<String> INPUT_KEYS =
            Set.of("ingredients", "ingredient", "input", "inputs", "key", "template", "base", "addition");
    private static final Set<String> OUTPUT_KEYS = Set.of("result", "results", "output", "outputs");

    private RecipeGraphEntries() {
    }

    public static List<RecipeGraph.Entry> fromPack(Map<String, String> files) {
        List<RecipeGraph.Entry> entries = new ArrayList<>();
        files.forEach((path, json) -> {
            String id = recipeId(path);
            if (id == null) {
                return;
            }
            try {
                Object parsed = ContractValidator.read(json);
                if (!(parsed instanceof Map<?, ?> recipe)) {
                    return;
                }
                String type = recipe.get("type") instanceof String text ? text : "";
                List<String> inputs = new ArrayList<>();
                List<String> outputs = new ArrayList<>();
                boolean tagged = false;
                for (var field : recipe.entrySet()) {
                    String key = String.valueOf(field.getKey());
                    if (INPUT_KEYS.contains(key)) {
                        tagged |= collect(field.getValue(), inputs, true);
                    } else if (OUTPUT_KEYS.contains(key)) {
                        collect(field.getValue(), outputs, false);
                    }
                }
                entries.add(new RecipeGraph.Entry(id, type, List.copyOf(inputs),
                        List.copyOf(outputs), tagged));
            } catch (Exception ignored) {
                // 解析不了的条目跳过
            }
        });
        return entries;
    }

    /** 递归收集 item/tag 之类的 id；返回是否遇到"标签式"输入。 */
    private static boolean collect(Object value, List<String> into, boolean inputSide) {
        boolean tagged = false;
        if (value instanceof Map<?, ?> map) {
            for (var field : map.entrySet()) {
                String key = String.valueOf(field.getKey());
                Object child = field.getValue();
                if ("tag".equals(key) && child instanceof String text) {
                    if (!into.contains("#" + text)) {
                        into.add("#" + text);
                    }
                    tagged = true;
                } else if (("item".equals(key) || "id".equals(key)) && child instanceof String text) {
                    if (!into.contains(text)) {
                        into.add(text);
                    }
                } else {
                    tagged |= collect(child, into, inputSide);
                }
            }
            return tagged;
        }
        if (value instanceof List<?> list) {
            for (Object item : list) {
                tagged |= collect(item, into, inputSide);
            }
            return tagged;
        }
        if (value instanceof String text && inputSide && text.contains(":")) {
            if (!into.contains(text)) {
                into.add(text);
            }
        }
        return false;
    }

    /** {@code data/<ns>/recipe/<path>.json} → {@code ns:path}（recipe/ 下可再分子目录）。 */
    private static String recipeId(String path) {
        if (!path.startsWith("data/") || !path.endsWith(".json")) {
            return null;
        }
        String[] parts = path.split("/");
        // data / <ns> / recipe / <name>.json —— 顶层配方只有 4 段
        if (parts.length < 4 || !"recipe".equals(parts[2])) {
            return null;
        }
        String namespace = parts[1];
        StringBuilder name = new StringBuilder();
        for (int i = 3; i < parts.length; i++) {
            if (i > 3) {
                name.append('/');
            }
            name.append(parts[i]);
        }
        String value = name.toString();
        value = value.substring(0, value.length() - ".json".length());
        return namespace + ":" + value;
    }
}
