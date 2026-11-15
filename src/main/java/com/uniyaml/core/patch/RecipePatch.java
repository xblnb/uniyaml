package com.uniyaml.core.patch;

import java.util.ArrayList;
import java.util.LinkedHashMap;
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
import com.uniyaml.core.recipe.RecipeFilter;
import com.uniyaml.core.recipe.RecipeFilterParser;

/**
 * 批量改写基线配方：{@code replace_input} / {@code replace_output}。
 *
 * <p>与 KubeJS 的 {@code event.replaceInput} 语义一致，但实现是<b>数据面</b>：
 * 从配方快照里取出完整 JSON，按字段原位替换，再以同名 id 写回我们的数据包
 * （我们的包在最顶层，因此覆盖原配方）。</p>
 */
public record RecipePatch(RecipeFilter match, List<Replacement> inputs, List<Replacement> outputs,
                          SourceSpan span) {

    public record Replacement(String from, String to) {
    }

    private static final Set<String> INPUT_KEYS = Set.of("ingredients", "ingredient", "input",
            "inputs", "key", "template", "base", "addition");
    private static final Set<String> OUTPUT_KEYS = Set.of("result", "results", "output", "outputs");

    public static List<RecipePatch> parse(YamlNode node, List<Diagnostic> diagnostics) {
        if (!(node instanceof YamlSeq seq)) {
            diagnostics.add(Diagnostic.error("UY004", node.span(), "`recipes_patch` 期望列表"));
            return List.of();
        }

        List<RecipePatch> patches = new ArrayList<>();
        int index = 0;
        for (YamlNode item : seq.items()) {
            index++;
            if (!(item instanceof YamlMap map)) {
                diagnostics.add(Diagnostic.error("UY004", item.span(),
                        "`recipes_patch` 的第 " + index + " 项期望映射"));
                continue;
            }

            RecipeFilter match = null;
            List<Replacement> inputs = new ArrayList<>();
            List<Replacement> outputs = new ArrayList<>();
            boolean ok = true;

            for (YamlEntry entry : map.entries()) {
                switch (entry.key()) {
                    case "match" -> {
                        if (entry.value() instanceof YamlMap filterMap) {
                            List<RecipeFilter> parsed = RecipeFilterParser.parseOne(filterMap, index,
                                    diagnostics);
                            if (!parsed.isEmpty()) {
                                match = parsed.get(0);
                            }
                        } else {
                            ok = false;
                            diagnostics.add(Diagnostic.error("UY004", entry.value().span(),
                                    "`match` 期望映射（id/output/input/type/mod）"));
                        }
                    }
                    case "replace_input" -> ok &= readReplacements(entry.value(), inputs, diagnostics);
                    case "replace_output" -> ok &= readReplacements(entry.value(), outputs, diagnostics);
                    default -> {
                        ok = false;
                        diagnostics.add(Diagnostic.error("UY002", entry.keySpan(),
                                        "`recipes_patch` 没有字段 `" + entry.key() + "`")
                                .withHint("可用字段: match, replace_input, replace_output"));
                    }
                }
            }

            if (match == null) {
                ok = false;
                diagnostics.add(Diagnostic.error("UY003", map.span(),
                        "`recipes_patch` 需要 `match` 指定作用范围"));
            }
            if (inputs.isEmpty() && outputs.isEmpty()) {
                ok = false;
                diagnostics.add(Diagnostic.error("UY003", map.span(),
                        "`recipes_patch` 至少需要 `replace_input` 或 `replace_output`"));
            }
            if (ok) {
                patches.add(new RecipePatch(match, List.copyOf(inputs), List.copyOf(outputs),
                        map.span()));
            }
        }
        return List.copyOf(patches);
    }

    private static boolean readReplacements(YamlNode node, List<Replacement> into,
                                            List<Diagnostic> diagnostics) {
        if (node instanceof YamlMap single) {
            Replacement replacement = readReplacement(single, diagnostics);
            if (replacement != null) {
                into.add(replacement);
                return true;
            }
            return false;
        }
        if (node instanceof YamlSeq seq) {
            boolean ok = true;
            for (YamlNode item : seq.items()) {
                if (item instanceof YamlMap map) {
                    Replacement replacement = readReplacement(map, diagnostics);
                    if (replacement != null) {
                        into.add(replacement);
                    } else {
                        ok = false;
                    }
                } else {
                    ok = false;
                    diagnostics.add(Diagnostic.error("UY004", item.span(),
                            "替换项期望映射（from/to）"));
                }
            }
            return ok;
        }
        diagnostics.add(Diagnostic.error("UY004", node.span(), "替换期望映射（from/to）或列表"));
        return false;
    }

    private static Replacement readReplacement(YamlMap map, List<Diagnostic> diagnostics) {
        String from = string(map, "from");
        String to = string(map, "to");
        if (from == null || to == null) {
            diagnostics.add(Diagnostic.error("UY003", map.span(),
                    "替换需要 `from` 与 `to`"));
            return null;
        }
        return new Replacement(from, to);
    }

    private static String string(YamlMap map, String key) {
        return map.entry(key)
                .filter(entry -> entry.value() instanceof YamlScalar scalar
                        && scalar.value() instanceof String)
                .map(entry -> (String) ((YamlScalar) entry.value()).value())
                .orElse(null);
    }

    /** 对一份配方 JSON 应用替换，返回替换次数（不修改输入，返回新结构）。 */
    @SuppressWarnings("unchecked")
    public Map<String, Object> apply(Map<String, Object> json) {
        int[] counter = {0};
        Object result = walk(json, Side.ROOT, counter);
        return result instanceof Map<?, ?> map ? (Map<String, Object>) map : json;
    }

    private enum Side {
        ROOT, INPUT, OUTPUT
    }

    @SuppressWarnings("unchecked")
    private Object walk(Object value, Side side, int[] counter) {
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> copy = new LinkedHashMap<>();
            for (var entry : map.entrySet()) {
                String key = String.valueOf(entry.getKey());
                Side childSide = INPUT_KEYS.contains(key) ? Side.INPUT
                        : OUTPUT_KEYS.contains(key) ? Side.OUTPUT
                        : side;
                copy.put(key, walk(entry.getValue(), childSide, counter));
            }
            return copy;
        }
        if (value instanceof List<?> list) {
            List<Object> copy = new ArrayList<>(list.size());
            for (Object item : list) {
                copy.add(walk(item, side, counter));
            }
            return copy;
        }
        if (value instanceof String text) {
            String replaced = replace(text, side);
            if (!replaced.equals(text)) {
                counter[0]++;
            }
            return replaced;
        }
        return value;
    }

    private String replace(String text, Side side) {
        List<Replacement> replacements = switch (side) {
            case INPUT -> inputs;
            case OUTPUT -> outputs;
            case ROOT -> List.of();
        };
        String result = text;
        for (Replacement replacement : replacements) {
            if (result.equals(replacement.from())) {
                result = replacement.to();
            } else if (result.startsWith("#") && result.substring(1).equals(replacement.from())) {
                result = "#" + replacement.to();
            }
        }
        return result;
    }
    /** 只用于调试：展示这条补丁。 */
    public String describe() {
        return match.describe() + " → inputs " + inputs.size() + " / outputs " + outputs.size();
    }

    /** 构造一条空补丁（供测试）。 */
    public static RecipePatch of(RecipeFilter match, List<Replacement> inputs,
                                 List<Replacement> outputs, SourceSpan span) {
        return new RecipePatch(match, inputs, outputs, span);
    }

    public Map<String, String> toMap() {
        Map<String, String> map = new LinkedHashMap<>();
        map.put("match", match.describe());
        return map;
    }
}
