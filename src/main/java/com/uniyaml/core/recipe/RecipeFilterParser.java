package com.uniyaml.core.recipe;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

import com.uniyaml.core.Diagnostic;
import com.uniyaml.core.Suggestions;
import com.uniyaml.core.YamlEntry;
import com.uniyaml.core.YamlMap;
import com.uniyaml.core.YamlNode;
import com.uniyaml.core.YamlScalar;
import com.uniyaml.core.YamlSeq;

/** 解析 {@code recipe_remove:} 的过滤列表。 */
public final class RecipeFilterParser {

    private static final Pattern ID = Pattern.compile("^[a-z0-9_.-]+:[a-z0-9_./-]+$");
    private static final Pattern NAMESPACE = Pattern.compile("^[a-z0-9_.-]+$");
    private static final Set<String> KEYS = Set.of("id", "output", "input", "type", "mod", "allow_orphans");

    private RecipeFilterParser() {
    }

    /** 解析单个过滤映射（供 recipes_patch 的 match 复用）。 */
    public static List<RecipeFilter> parseOne(YamlMap map, int index, List<Diagnostic> diagnostics) {
        List<RecipeFilter> single = parse(new com.uniyaml.core.YamlSeq(List.of(map), map.span()),
                diagnostics);
        return single;
    }

    public static List<RecipeFilter> parse(YamlSeq seq, List<Diagnostic> diagnostics) {
        List<RecipeFilter> filters = new ArrayList<>();
        int index = 0;

        for (YamlNode item : seq.items()) {
            String context = "配方过滤条件 #" + (index + 1) + " ";
            if (!(item instanceof YamlMap map)) {
                diagnostics.add(Diagnostic.error("UY004", item.span(),
                        context + "期望映射，实际是" + kindOf(item)));
                index++;
                continue;
            }

            String id = null;
            String output = null;
            String input = null;
            String type = null;
            String mod = null;
            boolean allowOrphans = false;
            boolean ok = true;

            for (YamlEntry entry : map.entries()) {
                if (!KEYS.contains(entry.key())) {
                    ok = false;
                    StringBuilder hint = new StringBuilder("可用字段: id, output, input, type, mod");
                    Optional<String> suggestion = Suggestions.closest(entry.key(), KEYS);
                    if (suggestion.isPresent()) {
                        hint.insert(0, "你是不是想写 `" + suggestion.get() + "`？\n");
                    }
                    diagnostics.add(Diagnostic.error("UY002", entry.keySpan(),
                            context + "没有字段 `" + entry.key() + "`").withHint(hint.toString()));
                    continue;
                }

                String value = read(entry, context, diagnostics);
                if (value == null) {
                    ok = false;
                    continue;
                }

                switch (entry.key()) {
                    case "id" -> id = value;
                    case "output" -> output = value;
                    case "input" -> input = value;
                    case "type" -> type = value;
                    case "mod" -> mod = value;
                    case "allow_orphans" -> allowOrphans = Boolean.parseBoolean(value);
                    default -> {
                    }
                }
            }

            if (id != null && !ID.matcher(id).matches()) {
                ok = false;
                diagnostics.add(Diagnostic.error("UY024", map.span(),
                                context + "的 `id` 不是合法配方 id: `" + id + "`")
                        .withHint("格式为 namespace:path，例如 minecraft:torch"));
            }
            if (output != null && !ID.matcher(output).matches()) {
                ok = false;
                diagnostics.add(Diagnostic.error("UY024", map.span(),
                                context + "的 `output` 不是合法物品 id: `" + output + "`")
                        .withHint("格式为 namespace:path，例如 minecraft:chest"));
            }
            if (input != null && !ID.matcher(input).matches()) {
                ok = false;
                diagnostics.add(Diagnostic.error("UY024", map.span(),
                                context + "的 `input` 不是合法物品 id: `" + input + "`")
                        .withHint("格式为 namespace:path，例如 minecraft:stick"));
            }
            if (type != null && !ID.matcher(type).matches()) {
                ok = false;
                diagnostics.add(Diagnostic.error("UY024", map.span(),
                                context + "的 `type` 不是合法配方类型 id: `" + type + "`")
                        .withHint("例如 minecraft:crafting_shaped"));
            }
            if (mod != null && !NAMESPACE.matcher(mod).matches()) {
                ok = false;
                diagnostics.add(Diagnostic.error("UY024", map.span(),
                        context + "的 `mod` 不是合法命名空间: `" + mod + "`"));
            }
            if (id == null && output == null && input == null && type == null && mod == null) {
                ok = false;
                diagnostics.add(Diagnostic.error("UY024", map.span(),
                        context + "至少要写一个条件")
                        .withHint("可用: id、output、input、type、mod"));
            }

            if (ok) {
                filters.add(new RecipeFilter(id, output, input, type, mod, allowOrphans, item.span()));
            }
            index++;
        }

        return filters;
    }

    private static String read(YamlEntry entry, String context, List<Diagnostic> diagnostics) {
        if (entry.value() instanceof YamlScalar scalar && scalar.value() instanceof String text) {
            return text;
        }
        diagnostics.add(Diagnostic.error("UY004", entry.value().span(),
                context + "的 `" + entry.key() + "` 期望字符串"));
        return null;
    }

    private static String kindOf(YamlNode node) {
        if (node instanceof YamlScalar) {
            return "标量";
        }
        if (node instanceof YamlSeq) {
            return "列表";
        }
        return "映射";
    }
}
