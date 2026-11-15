package com.uniyaml.core.tags;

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
                         SourceSpan span) {
    }

    private static final Set<String> KINDS = Set.of("item", "block", "fluid", "entity_type",
            "game_event", "damage_type");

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
        boolean replace = false;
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
                case "remove", "remove_all" -> {
                    ok = false;
                    diagnostics.add(Diagnostic.error("UY058", field.keySpan(),
                                    "数据包无法删除单个标签条目（`" + field.key() + "`）")
                            .withHint("用 `replace: true` 重建该标签，只写你想要的条目"));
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
                List.copyOf(values), tagEntry.keySpan())) : java.util.Optional.empty();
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
                    ignored -> new Entry(def.kind(), def.id()));
            if (def.replace()) {
                if (entry.replace && !entry.values.isEmpty()) {
                    diagnostics.add(Diagnostic.warning("UY059", def.span(),
                            "标签 `" + def.id() + "` 被多个文件整表替换，后者覆盖前者"));
                }
                entry.replace = true;
                entry.values.clear();
            }
            for (String value : def.values()) {
                if (!entry.values.contains(value)) {
                    entry.values.add(value);
                }
            }
        }

        Map<String, String> files = new LinkedHashMap<>();
        merged.values().forEach(entry -> files.put(path(entry.kind, entry.id),
                json(entry.replace, entry.values)));
        return files;
    }

    private static final class Entry {
        private final String kind;
        private final String id;
        private boolean replace;
        private final Set<String> values = new LinkedHashSet<>();

        private Entry(String kind, String id) {
            this.kind = kind;
            this.id = id;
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
        return "data/" + id.substring(0, colon) + "/tags/" + kind + "/"
                + id.substring(colon + 1) + ".json";
    }
}
