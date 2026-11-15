package com.uniyaml.core.topology;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.uniyaml.core.Diagnostic;
import com.uniyaml.core.SourceSpan;
import com.uniyaml.core.recipe.RecipeFilter;
import com.uniyaml.core.recipe.RecipeGraph;

/**
 * 拓扑分析：把"删配方 → 物品失去唯一来源""新增配方 → 形成循环"变成**编译期诊断**。
 *
 * <p>关键设计：诊断挂在 YAML 的行列位置上，跟着脚本一起出现在 lint 输出与
 * 游戏内 {@code /uniyaml errors} 里——不是跑一次就没人看的报告。</p>
 */
public final class TopologyAnalyzer {

    private TopologyAnalyzer() {
    }

    public static List<Diagnostic> analyze(List<RecipeGraph.Entry> baseline,
                                           List<RecipeGraph.Entry> added,
                                           List<RecipeFilter> filters,
                                           SourceSpan addedSpan,
                                           TopologyConfig config) {
        List<Diagnostic> diagnostics = new ArrayList<>();
        if (config.disabled() || (filters.isEmpty() && added.isEmpty())) {
            return diagnostics;
        }

        RecipeGraph baseGraph = RecipeGraph.of(baseline);

        // 1) 删除影响：命中配方被移走后，哪些物品失去唯一来源
        Map<String, List<String>> impact = baseGraph.removalImpact(filters);
        Set<String> reAdded = new LinkedHashSet<>();
        added.forEach(entry -> entry.outputs().forEach(reAdded::add));

        impact.forEach((recipeId, items) -> {
            List<String> unexpected = items.stream()
                    .filter(item -> !reAdded.contains(item))
                    .filter(item -> !config.orphanAllowed(item))
                    .toList();
            if (unexpected.isEmpty()) {
                return;
            }
            RecipeFilter filter = filterFor(filters, recipeId, baseGraph);
            if (filter != null && filter.allowOrphans()) {
                return;
            }
            SourceSpan span = filter == null ? addedSpan : filter.span();
            String shown = String.join("、", unexpected.stream().limit(5).toList());
            String suffix = unexpected.size() > 5 ? " 等 " + unexpected.size() + " 个" : "";
            diagnostics.add(Diagnostic.warning("UY042", span,
                            "删除配方 `" + recipeId + "` 后，这些物品失去唯一配方来源: " + shown + suffix)
                    .withHint("如为有意：在该过滤条件里写 `allow_orphans: true`，"
                            + "或在 `topology.allowed_orphans` 里列出物品 id"));
        });

        // 2) 新增配方形成的环：只看与新增内容相关的环，并支持白名单
        List<RecipeGraph.Entry> merged = new ArrayList<>();
        Set<String> removedIds = new LinkedHashSet<>(impact.keySet());
        for (RecipeGraph.Entry entry : baseline) {
            if (!removedIds.contains(entry.id())) {
                merged.add(entry);
            }
        }
        merged.addAll(added);

        RecipeGraph mergedGraph = RecipeGraph.of(merged);
        Set<Set<String>> baselineCycles = new java.util.HashSet<>();
        for (List<String> cycle : baseGraph.cycles()) {
            baselineCycles.add(new LinkedHashSet<>(cycle));
        }
        for (List<String> cycle : mergedGraph.cycles()) {
            if (config.cycleAllowed(cycle) || !touches(cycle, added)) {
                continue;
            }
            // 基线里本来就有的环，不是这次新增造成的——报出来就是误报
            if (baselineCycles.contains(new LinkedHashSet<>(cycle))) {
                continue;
            }
            SourceSpan span = cycleSpan(cycle, added, addedSpan);
            diagnostics.add(Diagnostic.warning("UY043", span,
                            "新增配方形成了循环依赖: " + String.join(" ⇄ ", cycle))
                    .withHint("如为设计上的闭环：在 `topology.allowed_cycles` 里列出这组物品"));
        }

        return diagnostics;
    }

    /** 环上有新增配方时，把诊断挂到那条配方的 YAML 行；找不到就退回调用方给的锚点。 */
    private static SourceSpan cycleSpan(List<String> cycle, List<RecipeGraph.Entry> added,
                                        SourceSpan fallback) {
        Set<String> items = new LinkedHashSet<>(cycle);
        for (RecipeGraph.Entry entry : added) {
            boolean related = entry.inputs().stream().anyMatch(items::contains)
                    || entry.outputs().stream().anyMatch(items::contains);
            if (!related) {
                continue;
            }
            SourceSpan span = com.uniyaml.core.recipe.RecipeSpans.INSTANCE.get(entry.id());
            if (span != null) {
                return span;
            }
        }
        return fallback;
    }

    private static boolean touches(List<String> cycle, List<RecipeGraph.Entry> added) {
        Set<String> cycleItems = new LinkedHashSet<>(cycle);
        for (RecipeGraph.Entry entry : added) {
            for (String item : entry.outputs()) {
                if (cycleItems.contains(item)) {
                    return true;
                }
            }
            for (String item : entry.inputs()) {
                if (cycleItems.contains(item)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static RecipeFilter filterFor(List<RecipeFilter> filters, String recipeId, RecipeGraph graph) {
        RecipeGraph.Entry entry = graph.entries().stream()
                .filter(candidate -> candidate.id().equals(recipeId))
                .findFirst().orElse(null);
        if (entry == null) {
            return filters.isEmpty() ? null : filters.get(0);
        }
        return filters.stream().filter(filter -> filter.matches(view(entry))).findFirst()
                .orElse(filters.isEmpty() ? null : filters.get(0));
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
}
