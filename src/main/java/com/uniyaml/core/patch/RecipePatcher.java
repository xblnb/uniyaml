package com.uniyaml.core.patch;

import com.uniyaml.core.McVersion;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.uniyaml.core.Diagnostic;
import com.uniyaml.core.JsonCanonical;
import com.uniyaml.core.contract.ContractValidator;
import com.uniyaml.core.recipe.RecipeFilter;

/** 把 {@link RecipePatch} 应用到配方快照上，产出覆盖用的数据包文件。 */
public final class RecipePatcher {

    private RecipePatcher() {
    }

    public static List<RecipePatch> get() {
        return RecipePatches.INSTANCE.get();
    }

    /**
     * @return 覆盖文件：{@code data/<ns>/recipe/<path>.json} -> 改写后的 JSON
     */
    public static Map<String, String> apply(Path baselineFile, List<RecipePatch> patches,
                                            List<Diagnostic> diagnostics) {
        Map<String, String> emitted = new LinkedHashMap<>();
        if (patches.isEmpty() || baselineFile == null || !Files.isRegularFile(baselineFile)) {
            return emitted;
        }

        Object root;
        try {
            root = ContractValidator.read(Files.readString(baselineFile, StandardCharsets.UTF_8));
        } catch (Exception e) {
            diagnostics.add(Diagnostic.warning("UY057", com.uniyaml.core.SourceSpan.point(baselineFile, 1, 1),
                    "读取配方快照失败，`recipes_patch` 跳过：" + e.getMessage()));
            return emitted;
        }
        if (!(root instanceof Map<?, ?> map) || !(map.get("recipes") instanceof List<?> recipes)) {
            return emitted;
        }

        Set<RecipePatch> matched = new LinkedHashSet<>();
        int patchedRecipes = 0;
        int skippedNoJson = 0;

        for (Object raw : recipes) {
            if (!(raw instanceof Map<?, ?> entry)) {
                continue;
            }
            String id = String.valueOf(entry.get("id"));
            String type = String.valueOf(entry.get("type"));
            List<String> inputs = strings(entry.get("inputs"));
            List<String> outputs = strings(entry.get("outputs"));
            RecipeView view = new RecipeView(id, type, inputs, outputs);

            List<RecipePatch> applicable = new ArrayList<>();
            for (RecipePatch patch : patches) {
                if (patch.match().matches(view)) {
                    applicable.add(patch);
                }
            }
            if (applicable.isEmpty()) {
                continue;
            }

            Object jsonText = entry.get("jsonText");
            if (!(jsonText instanceof String text)) {
                skippedNoJson++;
                continue;
            }
            Object parsed = ContractValidator.read(text);
            if (!(parsed instanceof Map<?, ?> parsedMap)) {
                continue;
            }
            @SuppressWarnings("unchecked")
            Map<String, Object> json = new LinkedHashMap<>((Map<String, Object>) parsedMap);

            int count = 0;
            for (RecipePatch patch : applicable) {
                Map<String, Object> before = json;
                json = patch.apply(json);
                if (!json.equals(before)) {
                    count++;
                    matched.add(patch);
                }
            }
            if (count == 0) {
                continue;
            }

            String path = packPath(id);
            if (path == null) {
                continue;
            }
            emitted.put(path, JsonCanonical.write(json) + "\n");
            patchedRecipes++;
        }

        for (RecipePatch patch : patches) {
            if (!matched.contains(patch)) {
                diagnostics.add(Diagnostic.warning("UY056", patch.span(),
                        "这条 `recipes_patch` 没有匹配到任何配方（或没有发生替换）"));
            }
        }
        if (skippedNoJson > 0) {
            diagnostics.add(Diagnostic.warning("UY057", com.uniyaml.core.SourceSpan.point(baselineFile, 1, 1),
                    skippedNoJson + " 条配方没有可编码的 JSON，跳过 patch（升级后重新导出快照）"));
        }
        return emitted;
    }

    /** 被 patch 的配方 id（用于避免基线+覆盖重复计入拓扑）。 */
    public static Set<String> patchedIds(Path baselineFile, List<RecipePatch> patches) {
        Set<String> ids = new LinkedHashSet<>();
        if (patches.isEmpty() || baselineFile == null || !Files.isRegularFile(baselineFile)) {
            return ids;
        }
        try {
            Object root = ContractValidator.read(Files.readString(baselineFile, StandardCharsets.UTF_8));
            if (!(root instanceof Map<?, ?> map) || !(map.get("recipes") instanceof List<?> recipes)) {
                return ids;
            }
            for (Object raw : recipes) {
                if (raw instanceof Map<?, ?> entry) {
                    RecipeView view = new RecipeView(String.valueOf(entry.get("id")),
                            String.valueOf(entry.get("type")),
                            strings(entry.get("inputs")), strings(entry.get("outputs")));
                    if (patches.stream().anyMatch(patch -> patch.match().matches(view))) {
                        ids.add(view.id());
                    }
                }
            }
        } catch (Exception ignored) {
            // 读失败就当没有
        }
        return ids;
    }

    private record RecipeView(String id, String type, List<String> inputs, List<String> outputs)
            implements com.uniyaml.core.recipe.RecipeView {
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

    private static String packPath(String id) {
        int colon = id.indexOf(':');
        if (colon <= 0) {
            return null;
        }
        return McVersion.current().dataPath(
                id.substring(0, colon), "recipe", id.substring(colon + 1));
    }
}
