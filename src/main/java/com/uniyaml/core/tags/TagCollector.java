package com.uniyaml.core.tags;

import com.uniyaml.core.McVersion;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.uniyaml.core.Diagnostic;
import com.uniyaml.core.SourceSpan;
import com.uniyaml.core.YamlEntry;
import com.uniyaml.core.YamlMap;
import com.uniyaml.core.YamlNode;
import com.uniyaml.core.YamlScalar;
import com.uniyaml.core.YamlSeq;

/**
 * 标签编辑（数据面）：{@code tags:} 生成 {@code data/<ns>/tags/<kind>/<path>.json}。
 *
 * <p>数据包只能"整表替换"或"追加"，无法删除单个条目——所以只支持
 * {@code add} 与 {@code replace: true}；写 {@code remove:} 会明确报错，而不是假装支持。</p>
 */
public final class TagCollector {

    public record TagDef(String kind, String id, boolean replace, List<String> values,
                         List<String> removed, boolean removeAll, SourceSpan span) {
    }

    private static final Set<String> KINDS = Set.of("item", "block", "fluid", "entity_type",
            "game_event", "damage_type");

    /** 支持的标签种类（补全与校验共用）。 */
    public static java.util.Set<String> kinds() {
        return KINDS;
    }

    private TagCollector() {
    }

    public static List<TagDef> parse(YamlMap node, List<Diagnostic> diagnostics) {
        List<TagDef> defs = new ArrayList<>();

        for (YamlEntry kindEntry : node.entries()) {
            String kind = kindEntry.key();
            if (!KINDS.contains(kind)) {
                diagnostics.add(Diagnostic.error("UY002", kindEntry.keySpan(),
                                "`tags` 不支持注册表类型 `" + kind + "`")
                        .withHint("可用: " + String.join(", ", KINDS.stream().sorted().toList())));
                continue;
            }
            if (!(kindEntry.value() instanceof YamlMap tags)) {
                diagnostics.add(Diagnostic.error("UY004", kindEntry.value().span(),
                        "`tags." + kind + "` 期望映射（标签 id -> 定义）"));
                continue;
            }
            for (YamlEntry tagEntry : tags.entries()) {
                parseTag(kind, tagEntry, diagnostics).ifPresent(defs::add);
            }
        }
        return List.copyOf(defs);
    }

    private static java.util.Optional<TagDef> parseTag(String kind, YamlEntry tagEntry,
                                                       List<Diagnostic> diagnostics) {
        if (!(tagEntry.value() instanceof YamlMap body)) {
            diagnostics.add(Diagnostic.error("UY004", tagEntry.value().span(),
                    "标签 `" + tagEntry.key() + "` 期望映射（add / replace）"));
            return java.util.Optional.empty();
        }

        List<String> values = new ArrayList<>();
        List<String> removed = new ArrayList<>();
        boolean replace = false;
        boolean removeAll = false;
        boolean ok = true;

        for (YamlEntry field : body.entries()) {
            switch (field.key()) {
                case "add" -> {
                    if (field.value() instanceof YamlSeq seq) {
                        for (YamlNode item : seq.items()) {
                            if (item instanceof YamlScalar scalar
                                    && scalar.value() instanceof String text) {
                                values.add(text);
                            } else {
                                ok = false;
                                diagnostics.add(Diagnostic.error("UY004", item.span(),
                                        "`add` 的每一项都应是 id 字符串"));
                            }
                        }
                    } else {
                        ok = false;
                        diagnostics.add(Diagnostic.error("UY004", field.value().span(),
                                "`add` 期望列表"));
                    }
                }
                case "replace" -> {
                    if (field.value() instanceof YamlScalar scalar
                            && scalar.value() instanceof Boolean flag) {
                        replace = flag;
                    } else {
                        ok = false;
                        diagnostics.add(Diagnostic.error("UY004", field.value().span(),
                                "`replace` 期望布尔值"));
                    }
                }
                case "remove" -> {
                    if (field.value() instanceof YamlSeq seq) {
                        for (YamlNode item : seq.items()) {
                            if (item instanceof YamlScalar scalar
                                    && scalar.value() instanceof String text) {
                                removed.add(text);
                            } else {
                                ok = false;
                                diagnostics.add(Diagnostic.error("UY004", item.span(),
                                        "`remove` 的每一项都应是 id 字符串"));
                            }
                        }
                    } else {
                        ok = false;
                        diagnostics.add(Diagnostic.error("UY004", field.value().span(),
                                "`remove` 期望列表"));
                    }
                }
                case "remove_all" -> {
                    if (field.value() instanceof YamlScalar scalar
                            && scalar.value() instanceof Boolean flag) {
                        removeAll = flag;
                    } else {
                        ok = false;
                        diagnostics.add(Diagnostic.error("UY004", field.value().span(),
                                "`remove_all` 期望布尔值"));
                    }
                }
                default -> {
                    ok = false;
                    diagnostics.add(Diagnostic.error("UY002", field.keySpan(),
                                    "标签定义没有字段 `" + field.key() + "`")
                            .withHint("可用字段: add, replace"));
                }
            }
        }

        return ok ? java.util.Optional.of(new TagDef(kind, tagEntry.key(), replace,
                List.copyOf(values), List.copyOf(removed), removeAll,
                tagEntry.keySpan())) : java.util.Optional.empty();
    }

    /** 聚合多个文件的标签定义并生成 JSON。 */
    public static Map<String, String> emit(List<TagDef> defs, List<Diagnostic> diagnostics) {
        Map<String, Entry> merged = new LinkedHashMap<>();
        for (TagDef def : defs) {
            String path = path(def.kind(), def.id());
            if (path == null) {
                diagnostics.add(Diagnostic.error("UY021", def.span(),
                        "标签 id `" + def.id() + "` 不合法（应为 namespace:path）"));
                continue;
            }
            Entry entry = merged.computeIfAbsent(def.kind() + "/" + def.id(),
                    ignored -> new Entry(def.kind(), def.id(), def.span()));
            if (def.removeAll()) {
                entry.removeAll = true;
                entry.values.clear();
                entry.removed.clear();
            }
            if (def.replace()) {
                if (entry.replace && !entry.values.isEmpty()) {
                    diagnostics.add(Diagnostic.warning("UY059", def.span(),
                            "标签 `" + def.id() + "` 被多个文件整表替换，后者覆盖前者"));
                }
                entry.replace = true;
                entry.values.clear();
                entry.removed.clear();
                entry.removeAll = false;
            }
            entry.removed.addAll(def.removed());
            for (String value : def.values()) {
                if (!entry.values.contains(value)) {
                    entry.values.add(value);
                }
            }
        }

        Map<String, String> files = new LinkedHashMap<>();
        for (Entry entry : merged.values()) {
            Set<String> values = entry.values;
            boolean replace = entry.replace;
            if (entry.removeAll || !entry.removed.isEmpty()) {
                List<String> base = baseContents(entry.kind, entry.id);
                if (base.isEmpty()) {
                    diagnostics.add(Diagnostic.error("UY058", entry.span,
                                    "标签 `" + entry.id + "` 的 remove 需要注册表快照里的原内容")
                            .withHint("启动一次服务端刷新 registry.json；"
                                    + "或改用 `replace: true` 手写完整列表"));
                    continue;
                }
                Set<String> mergedValues = new LinkedHashSet<>(base);
                if (entry.removeAll) {
                    mergedValues.clear();
                }
                mergedValues.removeAll(entry.removed);
                mergedValues.addAll(entry.values);
                values = mergedValues;
                replace = true;
            }
            files.put(path(entry.kind, entry.id), json(replace, values));
        }
        return files;
    }

    /** 原标签内容（来自服务端导出的注册表快照）。 */
    private static List<String> baseContents(String kind, String id) {
        var snapshot = com.uniyaml.core.registry.RegistrySnapshot.INSTANCE;
        return switch (kind) {
            case "item" -> snapshot.tagItems(id);
            case "block" -> snapshot.tagBlocks(id);
            default -> List.of();
        };
    }

    private static final class Entry {
        private final String kind;
        private final String id;
        private boolean replace;
        private boolean removeAll;
        private final Set<String> values = new LinkedHashSet<>();
        private final Set<String> removed = new LinkedHashSet<>();
        private final SourceSpan span;

        private Entry(String kind, String id, SourceSpan span) {
            this.kind = kind;
            this.id = id;
            this.span = span;
        }
    }
    private static String json(boolean replace, Set<String> values) {
        StringBuilder out = new StringBuilder("{\n");
        out.append("  \"replace\": ").append(replace).append(",\n");
        out.append("  \"values\": [");
        int index = 0;
        for (String value : values) {
            if (index++ > 0) {
                out.append(", ");
            }
            out.append(com.uniyaml.core.JsonWriter.quote(value));
        }
        out.append("]\n}");
        return out.toString();
    }

    private static String path(String kind, String id) {
        int colon = id.indexOf(':');
        if (colon <= 0) {
            return null;
        }
        return McVersion.current().dataPath(
                id.substring(0, colon), "tags/" + kind, id.substring(colon + 1));
    }
}
