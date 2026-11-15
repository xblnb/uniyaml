package com.uniyaml.core.assertion;

import java.util.ArrayList;
import java.util.List;

import com.uniyaml.core.Diagnostic;
import com.uniyaml.core.SourceSpan;
import com.uniyaml.core.YamlEntry;
import com.uniyaml.core.YamlMap;
import com.uniyaml.core.YamlNode;
import com.uniyaml.core.YamlScalar;
import com.uniyaml.core.YamlSeq;

/**
 * 断言：固定谓词 + 参数，<b>不是</b>表达式语言。
 *
 * <p>允许的谓词（其它一律报错）：</p>
 * <ul>
 *   <li>{@code no_recipe_outputs: [物品 id]}</li>
 *   <li>{@code every_item_has_lang: [语言代码]}</li>
 *   <li>{@code no_cycle_outside: [[物品 id, ...]]}</li>
 *   <li>{@code all_references_exist: true}</li>
 * </ul>
 */
public record Assertion(String kind, List<String> items, List<String> langs,
                        List<List<String>> cycles, SourceSpan span) {

    public static final List<String> KINDS = List.of(
            "no_recipe_outputs", "every_item_has_lang", "no_cycle_outside", "all_references_exist");

    /** 解析 {@code assert:} 的列表。 */
    public static List<Assertion> parse(YamlNode node, List<Diagnostic> diagnostics) {
        if (!(node instanceof YamlSeq seq)) {
            diagnostics.add(Diagnostic.error("UY004", node.span(), "`assert` 期望列表"));
            return List.of();
        }

        List<Assertion> result = new ArrayList<>();
        for (YamlNode item : seq.items()) {
            if (!(item instanceof YamlMap map) || map.entries().size() != 1) {
                diagnostics.add(Diagnostic.error("UY051", item.span(),
                                "每条断言必须是「一个谓词: 参数」的映射")
                        .withHint("可用谓词: " + String.join(", ", KINDS)));
                continue;
            }
            YamlEntry entry = map.entries().get(0);
            if (!KINDS.contains(entry.key())) {
                diagnostics.add(Diagnostic.error("UY051", entry.keySpan(),
                                "未知断言 `" + entry.key() + "`")
                        .withHint("可用谓词: " + String.join(", ", KINDS)));
                continue;
            }

            switch (entry.key()) {
                case "no_recipe_outputs" -> {
                    List<String> items = strings(entry.value(), diagnostics, entry.key());
                    if (items != null) {
                        result.add(new Assertion(entry.key(), List.copyOf(items), List.of(),
                                List.of(), item.span()));
                    }
                }
                case "every_item_has_lang" -> {
                    List<String> langs = strings(entry.value(), diagnostics, entry.key());
                    if (langs != null) {
                        result.add(new Assertion(entry.key(), List.of(), List.copyOf(langs),
                                List.of(), item.span()));
                    }
                }
                case "no_cycle_outside" -> {
                    List<List<String>> cycles = new ArrayList<>();
                    if (entry.value() instanceof YamlSeq outer) {
                        for (YamlNode cycle : outer.items()) {
                            if (cycle instanceof YamlSeq inner) {
                                List<String> ids = new ArrayList<>();
                                for (YamlNode id : inner.items()) {
                                    if (id instanceof YamlScalar scalar
                                            && scalar.value() instanceof String text) {
                                        ids.add(text);
                                    }
                                }
                                if (ids.size() > 1) {
                                    cycles.add(List.copyOf(ids));
                                }
                            }
                        }
                        result.add(new Assertion(entry.key(), List.of(), List.of(),
                                List.copyOf(cycles), item.span()));
                    } else {
                        diagnostics.add(Diagnostic.error("UY004", entry.value().span(),
                                "`no_cycle_outside` 期望「物品 id 列表」的列表"));
                    }
                }
                case "all_references_exist" -> {
                    if (entry.value() instanceof YamlScalar scalar
                            && scalar.value() instanceof Boolean flag && flag) {
                        result.add(new Assertion(entry.key(), List.of(), List.of(), List.of(),
                                item.span()));
                    } else {
                        diagnostics.add(Diagnostic.error("UY004", entry.value().span(),
                                "`all_references_exist` 只接受 true"));
                    }
                }
                default -> {
                }
            }
        }
        return List.copyOf(result);
    }

    private static List<String> strings(YamlNode node, List<Diagnostic> diagnostics, String kind) {
        if (!(node instanceof YamlSeq seq)) {
            diagnostics.add(Diagnostic.error("UY004", node.span(),
                    "`" + kind + "` 期望物品 id 列表"));
            return null;
        }
        List<String> result = new ArrayList<>();
        for (YamlNode item : seq.items()) {
            if (item instanceof YamlScalar scalar && scalar.value() instanceof String text) {
                result.add(text);
            } else {
                diagnostics.add(Diagnostic.error("UY004", item.span(),
                        "`" + kind + "` 的每一项都应是字符串"));
            }
        }
        return result;
    }
}
