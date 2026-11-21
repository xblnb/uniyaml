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

    public static Map<String, Object> analyze(LspFeatures.Doc doc, int line, int character) {
        Map<String, Object> error = new LinkedHashMap<>();
        if (doc == null) {
            error.put("error", "没有打开的文档");
            return error;
        }
        YamlEntry targetEntry;
        try {
            YamlNode root = YamlReader.read(new SourceFile(doc.path(), doc.text())).root();
            if (!(root instanceof YamlMap map)) {
                error.put("error", "根节点不是映射");
                return error;
            }
            YamlNode recipes = map.entry("recipes").map(YamlEntry::value).orElse(null);
            if (!(recipes instanceof YamlMap entries)) {
                error.put("error", "当前文档没有 recipes 映射");
                return error;
            }
            targetEntry = null;
            for (YamlEntry entry : entries.entries()) {
                if (contains(entry.keySpan(), line, character)
                        || contains(entry.value().span(), line, character)) {
                    targetEntry = entry;
                    break;
                }
            }
            if (targetEntry == null && entries.entries().size() == 1) {
                targetEntry = entries.entries().get(0);
            }
        } catch (Exception e) {
            error.put("error", "解析失败：" + e.getMessage());
            return error;
        }
        if (targetEntry == null) {
            error.put("error", "光标不在配方声明上");
            return error;
        }

        String id = targetEntry.key();
        Map<String, RecipeGraph.Entry> merged = new LinkedHashMap<>();
        for (RecipeGraph.Entry entry : TopologyBaseline.INSTANCE.entries()) {
            merged.put(entry.id(), entry);
        }
        List<RecipeGraph.Entry> documentEntries = documentEntries(doc);
        for (RecipeGraph.Entry entry : documentEntries) {
            merged.put(entry.id(), entry);
        }
        RecipeGraph.Entry target = merged.remove(id);
        if (target == null) {
            error.put("error", "配方 `" + id + "` 没有生成条目，无法做影响分析");
            return error;
        }

        Map<String, List<String>> producers = new LinkedHashMap<>();
        for (RecipeGraph.Entry entry : merged.values()) {
            for (String output : entry.outputs()) {
                producers.computeIfAbsent(output, key -> new ArrayList<>()).add(entry.id());
            }
        }

        List<Map<String, Object>> onlySource = new ArrayList<>();
        List<Map<String, Object>> stillAvailable = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (String output : target.outputs()) {
            if (output.startsWith("#") || !seen.add(output)) {
                continue;
            }
            List<String> remaining = producers.getOrDefault(output, List.of());
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("item", output);
            if (remaining.isEmpty()) {
                row.put("kind", "only_source");
                onlySource.add(row);
            } else {
                row.put("kind", "still_available");
                row.put("producers", remaining.size());
                row.put("examples", remaining.subList(0, Math.min(3, remaining.size())));
                stillAvailable.add(row);
            }
        }

        Map<String, Object> counts = new LinkedHashMap<>();
        counts.put("onlySource", onlySource.size());
        counts.put("stillAvailable", stillAvailable.size());
        counts.put("outputs", target.outputs().size());
        counts.put("affected", onlySource.size());

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", id);
        result.put("kind", "recipe");
        result.put("type", target.type());
        result.put("inputs", target.inputs());
        result.put("outputs", target.outputs());
        result.put("onlySource", onlySource);
        result.put("stillAvailable", stillAvailable);
        result.put("counts", counts);
        result.put("analysisScope", "配方层");
        result.put("baselineLoaded", TopologyBaseline.INSTANCE.loaded());
        result.put("baselineRecipes", TopologyBaseline.INSTANCE.entries().size());
        result.put("documentRecipes", documentEntries.size());
        result.put("deleteRange", rangeJson(doc.text(), targetEntry));
        result.put("message", onlySource.isEmpty()
                ? "删除后，该配方的产出仍可从其他配方获得"
                : "删除后，" + onlySource.size() + " 个物品失去唯一配方来源");
        return result;
    }

    /** 当前文档相对 originalText 的修改影响（配方层）。 */
    public static Map<String, Object> analyzeModification(LspFeatures.Doc doc, String originalText) {
        Map<String, Object> error = new LinkedHashMap<>();
        if (doc == null || originalText == null) {
            error.put("error", "没有原始文本");
            return error;
        }
        if (originalText.equals(doc.text())) {
            error.put("error", "当前文档没有未保存的修改");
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
        result.put("analysisScope", "配方层");
        result.put("baselineLoaded", TopologyBaseline.INSTANCE.loaded());
        result.put("baselineRecipes", TopologyBaseline.INSTANCE.entries().size());
        result.put("message", lost.isEmpty()
                ? "修改没有让任何物品失去唯一配方来源"
                : "修改后，" + lost.size() + " 个物品失去唯一配方来源");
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
    private static List<RecipeGraph.Entry> documentEntries(LspFeatures.Doc doc) {
        return entriesFor(doc.path(), doc.text());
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
