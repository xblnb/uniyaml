package com.uniyaml.core.assertion;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.uniyaml.core.Diagnostic;
import com.uniyaml.core.recipe.RecipeGraph;
import com.uniyaml.core.registry.RegistrySnapshot;

/**
 * 断言求值：每个谓词只做一件确定的事，失败信息必须结构化（哪个物品/哪条配方）。
 */
public final class AssertionChecker {

    private AssertionChecker() {
    }

    /**
     * @param finalEntries 最终生效的配方（基线 - 删除 + 新增）
     * @param generated    本次生成的资源（用来查 lang 文件）
     */
    public static List<Diagnostic> check(List<Assertion> assertions, List<RecipeGraph.Entry> finalEntries,
                                         Map<String, String> generated) {
        List<Diagnostic> diagnostics = new ArrayList<>();
        if (assertions.isEmpty()) {
            return diagnostics;
        }

        RecipeGraph graph = RecipeGraph.of(finalEntries);
        Set<String> produced = new LinkedHashSet<>();
        graph.entries().forEach(entry -> produced.addAll(entry.outputs()));

        for (Assertion assertion : assertions) {
            switch (assertion.kind()) {
                case "no_recipe_outputs" -> {
                    for (String item : assertion.items()) {
                        if (produced.contains(item)) {
                            diagnostics.add(Diagnostic.error("UY050", assertion.span(),
                                            "断言失败：仍有配方产出 `" + item + "`")
                                    .withHint("删除对应配方，或调整 `no_recipe_outputs`"));
                        }
                    }
                }
                case "every_item_has_lang" -> checkLang(assertion, generated, diagnostics);
                case "no_cycle_outside" -> {
                    for (List<String> cycle : graph.cycles()) {
                        if (!allowed(cycle, assertion.cycles())) {
                            diagnostics.add(Diagnostic.error("UY050", assertion.span(),
                                            "断言失败：出现未允许的循环依赖: "
                                                    + String.join(" ⇄ ", cycle))
                                    .withHint("把该循环加入 `no_cycle_outside`，或修掉依赖"));
                        }
                    }
                }
                case "all_references_exist" -> {
                    if (!RegistrySnapshot.INSTANCE.loaded()) {
                        diagnostics.add(Diagnostic.warning("UY052", assertion.span(),
                                "跳过 `all_references_exist`：没有注册表快照（先启动一次服务端）"));
                        continue;
                    }
                    int unknown = 0;
                    for (RecipeGraph.Entry entry : graph.entries()) {
                        for (String item : entry.outputs()) {
                            if (!item.startsWith("#") && !RegistrySnapshot.INSTANCE.hasItem(item)
                                    && !RegistrySnapshot.INSTANCE.hasBlock(item)) {
                                unknown++;
                            }
                        }
                    }
                    if (unknown > 0) {
                        diagnostics.add(Diagnostic.error("UY050", assertion.span(),
                                "断言失败：" + unknown + " 个产物不在注册表快照里"));
                    }
                }
                default -> {
                }
            }
        }
        return diagnostics;
    }

    private static void checkLang(Assertion assertion, Map<String, String> generated,
                                  List<Diagnostic> diagnostics) {
        java.util.List<String> items = new java.util.ArrayList<>();
        generated.keySet().forEach(path -> {
            if (path.startsWith("assets/") && path.contains("/models/item/") && path.endsWith(".json")) {
                String rest = path.substring("assets/".length());
                String namespace = rest.substring(0, rest.indexOf('/'));
                String file = rest.substring(rest.indexOf("/models/item/") + "/models/item/".length());
                items.add(namespace + ":" + file.substring(0, file.length() - ".json".length()));
            }
        });

        for (String language : assertion.langs()) {
            java.util.Map<String, java.util.Set<String>> keysByNamespace = new java.util.HashMap<>();
            generated.forEach((path, json) -> {
                if (path.startsWith("assets/") && path.contains("/lang/" + language + ".json")) {
                    String rest = path.substring("assets/".length());
                    String namespace = rest.substring(0, rest.indexOf('/'));
                    Object parsed = com.uniyaml.core.contract.ContractValidator.read(json);
                    java.util.Set<String> keys = keysByNamespace
                            .computeIfAbsent(namespace, ignored -> new java.util.LinkedHashSet<>());
                    if (parsed instanceof Map<?, ?> map) {
                        map.keySet().forEach(key -> keys.add(String.valueOf(key)));
                    }
                }
            });

            if (keysByNamespace.isEmpty()) {
                diagnostics.add(Diagnostic.error("UY050", assertion.span(),
                        "断言失败：没有生成 `" + language + "` 语言文件"));
                continue;
            }

            int missing = 0;
            for (String item : items) {
                int colon = item.indexOf(':');
                String namespace = item.substring(0, colon);
                String path = item.substring(colon + 1);
                java.util.Set<String> keys = keysByNamespace.get(namespace);
                if (keys == null || !keys.contains("item." + namespace + "." + path)) {
                    missing++;
                }
            }
            if (missing > 0) {
                diagnostics.add(Diagnostic.error("UY050", assertion.span(),
                        "断言失败：" + missing + " 个物品缺少 `" + language + "` 语言条目"));
            }
        }
    }
    /** 最终生效的配方：基线减去被删除的，再加上本次生成的。 */
    public static List<RecipeGraph.Entry> finalEntries(List<RecipeGraph.Entry> baseline,
                                                       List<RecipeGraph.Entry> added,
                                                       List<com.uniyaml.core.recipe.RecipeFilter> filters) {
        List<RecipeGraph.Entry> result = new ArrayList<>();
        for (RecipeGraph.Entry entry : baseline) {
            boolean removed = filters.stream().anyMatch(filter -> filter.matches(view(entry)));
            if (!removed) {
                result.add(entry);
            }
        }
        result.addAll(added);
        return result;
    }

    private static com.uniyaml.core.recipe.RecipeView view(RecipeGraph.Entry entry) {
        return new com.uniyaml.core.recipe.RecipeView() {
            @Override
            public String id() {
                return entry.id();
            }

            @Override
            public String type() {
                return entry.type();
            }

            @Override
            public List<String> outputs() {
                return entry.outputs();
            }

            @Override
            public List<String> inputs() {
                return entry.inputs();
            }
        };
    }
    private static boolean allowed(List<String> cycle, List<List<String>> allowed) {
        if (allowed.isEmpty()) {
            return false;
        }
        Set<String> actual = new LinkedHashSet<>(cycle);
        for (List<String> group : allowed) {
            if (group.size() == actual.size() && actual.containsAll(group)) {
                return true;
            }
        }
        return false;
    }
}
