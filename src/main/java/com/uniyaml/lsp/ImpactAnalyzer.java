package com.uniyaml.lsp;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.uniyaml.core.DatapackEmitter;
import com.uniyaml.core.DirectiveRegistry;
import com.uniyaml.core.ScriptCompiler;
import com.uniyaml.core.SourceFile;
import com.uniyaml.core.SourceSpan;
import com.uniyaml.core.YamlEntry;
import com.uniyaml.core.YamlMap;
import com.uniyaml.core.YamlNode;
import com.uniyaml.core.YamlReader;
import com.uniyaml.core.topology.RecipeGraphEntries;
import com.uniyaml.core.recipe.RecipeGraph;
import com.uniyaml.core.topology.TopologyBaseline;

/**
 * 安全删除/影响分析：只对“删除后仍存在的配方来源”做静态分析。
 *
 * <p>结论固定标注为“配方层”，不把战利品表、交易、世界生成算进来；这是为了避免
 * 把“失去唯一配方来源”误写成“不可获得”。</p>
 */
public final class ImpactAnalyzer {

    private ImpactAnalyzer() {
    }

    /** 当前文档相对 originalText 的修改影响（配方层）。 */
    public static Map<String, Object> analyzeModification(LspFeatures.Doc doc, String originalText) {
        Map<String, Object> error = new LinkedHashMap<>();
        if (doc == null || originalText == null) {
            error.put("error", L10n.tr("没有原始文本", "no original text"));
            return error;
        }
        if (originalText.equals(doc.text())) {
            error.put("error", L10n.tr("当前文档没有未保存的修改", "the document has no unsaved changes"));
            return error;
        }
        Map<String, RecipeGraph.Entry> oldEntries = mergedEntries(doc.path(), originalText);
        Map<String, RecipeGraph.Entry> newEntries = mergedEntries(doc.path(), doc.text());
        Map<String, List<String>> oldProducers = producerMap(oldEntries);
        Map<String, List<String>> newProducers = producerMap(newEntries);
        Set<String> items = new LinkedHashSet<>();
        items.addAll(oldProducers.keySet());
        items.addAll(newProducers.keySet());
        List<Map<String, Object>> lost = new ArrayList<>();
        List<Map<String, Object>> gained = new ArrayList<>();
        for (String item : items) {
            List<String> before = oldProducers.getOrDefault(item, List.of());
            List<String> after = newProducers.getOrDefault(item, List.of());
            if (!before.isEmpty() && after.isEmpty()) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("item", item);
                row.put("before", before);
                lost.add(row);
            } else if (before.isEmpty() && !after.isEmpty()) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("item", item);
                row.put("after", after);
                gained.add(row);
            }
        }
        Map<String, Object> counts = new LinkedHashMap<>();
        counts.put("lost", lost.size());
        counts.put("gained", gained.size());
        counts.put("oldRecipes", oldEntries.size());
        counts.put("newRecipes", newEntries.size());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("kind", "modification");
        result.put("lostSources", lost);
        result.put("gainedSources", gained);
        result.put("counts", counts);
        result.put("analysisScope", L10n.tr("配方层", "Recipe layer"));
        result.put("baselineLoaded", TopologyBaseline.INSTANCE.loaded());
        result.put("baselineRecipes", TopologyBaseline.INSTANCE.entries().size());
        result.put("message", lost.isEmpty()
                ? L10n.tr("修改没有让任何物品失去唯一配方来源", "The change removes no item's only recipe source")
                : L10n.tr("修改后，", "After the change, ") + lost.size() + L10n.tr(" 个物品失去唯一配方来源", " item(s) lose their only recipe source"));
        return result;
    }

    private static Map<String, RecipeGraph.Entry> mergedEntries(Path path, String text) {
        Map<String, RecipeGraph.Entry> merged = new LinkedHashMap<>();
        for (RecipeGraph.Entry entry : TopologyBaseline.INSTANCE.entries()) {
            merged.put(entry.id(), entry);
        }
        for (RecipeGraph.Entry entry : entriesFor(path, text)) {
            merged.put(entry.id(), entry);
        }
        return merged;
    }

    private static Map<String, List<String>> producerMap(Map<String, RecipeGraph.Entry> entries) {
        Map<String, List<String>> producers = new LinkedHashMap<>();
        for (RecipeGraph.Entry entry : entries.values()) {
            for (String output : entry.outputs()) {
                producers.computeIfAbsent(output, key -> new ArrayList<>()).add(entry.id());
            }
        }
        return producers;
    }
    private static List<RecipeGraph.Entry> entriesFor(Path path, String text) {
        List<RecipeGraph.Entry> entries = new ArrayList<>();
        try {
            var compiled = new ScriptCompiler(DirectiveRegistry.builtin())
                    .compile(new SourceFile(path, text));
            var files = DatapackEmitter.emit(compiled.instructions(), new ArrayList<>());
            entries.addAll(RecipeGraphEntries.fromPack(files));
        } catch (Exception ignored) {
            // 生成失败时只用基线；影响分析仍可用，但会少掉当前文档新增的配方
        }
        return entries;
    }

    private static boolean contains(SourceSpan span, int line, int character) {
        if (span == null) {
            return false;
        }
        if (line < span.startLine() || line > span.endLine()) {
            return false;
        }
        if (line == span.startLine() && character < span.startColumn()) {
            return false;
        }
        if (line == span.endLine() && character > span.endColumn()) {
            return false;
        }
        return true;
    }

    private static Map<String, Object> rangeJson(String text, YamlEntry entry) {
        int startLine = entry.keySpan().startLine();
        String[] lines = text.split("\\n", -1);
        for (int i = Math.max(0, startLine - 2); i < Math.min(lines.length, startLine + 3); i++) {
            if (lines[i].trim().startsWith(entry.key() + ":")) {
                startLine = i;
                break;
            }
        }
        Map<String, Object> start = new LinkedHashMap<>();
        start.put("line", startLine);
        start.put("character", 0);
        Map<String, Object> end = new LinkedHashMap<>();
        end.put("line", entry.value().span().endLine());
        end.put("character", entry.value().span().endColumn());
        Map<String, Object> range = new LinkedHashMap<>();
        range.put("start", start);
        range.put("end", end);
        return range;
    }
}
