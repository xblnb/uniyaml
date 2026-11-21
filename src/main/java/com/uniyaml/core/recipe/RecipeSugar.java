package com.uniyaml.core.recipe;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.uniyaml.core.Diagnostic;
import com.uniyaml.core.YamlEntry;
import com.uniyaml.core.YamlMap;
import com.uniyaml.core.YamlNode;
import com.uniyaml.core.YamlScalar;
import com.uniyaml.core.YamlSeq;

/**
 * 配方体的"数据包缩写"：把玩家常写的简写展开成真实数据包 JSON。
 *
 * <p>覆盖两类：</p>
 * <ul>
 *   <li>任意模组配方里的原料/产物简写：{@code minecraft:stone} → {@code {item: ...}}，
 *       {@code "#minecraft:planks"} → {@code {tag: ...}}，
 *       {@code {fluid: ..., amount: ...}} → NeoForge 的 single fluid 元素；</li>
 *   <li>机械动力序列装配：{@code assembly:} 展开成 {@code create:sequenced_assembly}
 *       所需的 sequence / transitional_item / loops / results。</li>
 * </ul>
 */
public final class RecipeSugar {

    private static final Set<String> INGREDIENT_KEYS = Set.of(
            "ingredients", "ingredient", "input", "inputs");
    private static final Set<String> RESULT_KEYS = Set.of("results", "outputs");
    private static final Set<String> STACK_KEYS = Set.of(
            "output", "result", "sapling", "transitional", "transitional_item", "base", "addition",
            "template");

    private RecipeSugar() {
    }

    // ---------------------------------------------------------------- 通用简写

    /** 把未知/模组类型配方体的一个节点展开成纯 JSON。 */
    public static Object value(String key, YamlNode node) {
        if (node instanceof YamlScalar scalar) {
            Object raw = scalar.value();
            if (raw instanceof String text && STACK_KEYS.contains(key) && looksLikeId(text)) {
                return stack(text);
            }
            return raw;
        }
        if (node instanceof YamlSeq seq) {
            List<Object> list = new ArrayList<>();
            for (YamlNode item : seq.items()) {
                if (INGREDIENT_KEYS.contains(key)) {
                    list.add(ingredient(item));
                } else if (RESULT_KEYS.contains(key)) {
                    list.add(result(item));
                } else {
                    list.add(value(key, item));
                }
            }
            return list;
        }
        if (node instanceof YamlMap map) {
            Map<String, Object> object = new LinkedHashMap<>();
            for (YamlEntry entry : map.entries()) {
                object.put(entry.key(), value(entry.key(), entry.value()));
            }
            return object;
        }
        return null;
    }

    private static Object ingredient(YamlNode node) {
        if (node instanceof YamlScalar scalar && scalar.value() instanceof String text) {
            return stack(text);
        }
        if (node instanceof YamlSeq seq) {
            List<Object> list = new ArrayList<>();
            for (YamlNode item : seq.items()) {
                list.add(ingredient(item));
            }
            return list;
        }
        if (node instanceof YamlMap map) {
            Map<String, Object> object = new LinkedHashMap<>();
            for (YamlEntry entry : map.entries()) {
                object.put(entry.key(), value(entry.key(), entry.value()));
            }
            if (object.containsKey("fluid") && !object.containsKey("type")) {
                Map<String, Object> fluid = new LinkedHashMap<>();
                fluid.put("type", "neoforge:single");
                fluid.putAll(object);
                return fluid;
            }
            return object;
        }
        return null;
    }

    private static Object result(YamlNode node) {
        if (node instanceof YamlScalar scalar && scalar.value() instanceof String text) {
            return stackResult(text.startsWith("#") ? text.substring(1) : text);
        }
        return value("results", node);
    }

    /**
     * 产物 id → 目标版本的物品栈形状。
     *
     * <p>1.21.1 是 {@code {"id": ...}}；1.20.1 是 {@code {"item": ...}}。
     * 模组配方（Create 序列装配等）在两个版本上的 JSON 形状同样不同，所以走这里。</p>
     */
    private static Map<String, Object> stackResult(String id) {
        return Map.of(com.uniyaml.core.McVersion.current().stackKey(), id);
    }

    static Map<String, Object> stack(String text) {
        Map<String, Object> stack = new LinkedHashMap<>();
        if (text.startsWith("#")) {
            stack.put("tag", text.substring(1));
        } else {
            stack.put("item", text);
        }
        return stack;
    }

    private static boolean looksLikeId(String text) {
        return text.indexOf(':') > 0 && text.indexOf(' ') < 0;
    }

    // ---------------------------------------------------------------- 序列装配

    /** {@code assembly:} → {@code create:sequenced_assembly}。 */
    public static boolean assembly(String id, YamlEntry assemblyEntry, Map<String, Object> json,
                                   List<Diagnostic> diagnostics) {
        if (!(assemblyEntry.value() instanceof YamlMap assembly)) {
            diagnostics.add(Diagnostic.error("UY004", assemblyEntry.value().span(),
                    "`assembly` 必须是映射（input / transitional / results / steps）"));
            return false;
        }
        boolean ok = true;
        for (YamlEntry field : assembly.entries()) {
            if (!Set.of("input", "transitional", "loops", "results", "steps").contains(field.key())) {
                ok = false;
                diagnostics.add(Diagnostic.error("UY002", field.keySpan(),
                                "`assembly` 没有字段 `" + field.key() + "`")
                        .withHint("可用字段: input, transitional, loops, results, steps"));
            }
        }
        if (!ok) {
            return false;
        }

        String input = requiredId(assembly, "input", diagnostics);
        String transitional = requiredId(assembly, "transitional", diagnostics);
        if (input == null || transitional == null) {
            return false;
        }

        YamlEntry stepsEntry = assembly.entry("steps").orElse(null);
        if (stepsEntry == null || !(stepsEntry.value() instanceof YamlSeq steps) || steps.items().isEmpty()) {
            diagnostics.add(Diagnostic.error("UY003", assembly.span(),
                            "序列装配缺少 `steps`（至少一步）")
                    .withHint("例如：\n  steps:\n    - filling: {fluid: minecraft:lava, amount: 1000}\n"
                            + "    - pressing: {}"));
            return false;
        }

        List<Object> sequence = new ArrayList<>();
        for (YamlNode stepNode : steps.items()) {
            Map<String, Object> step = step(stepNode, transitional, diagnostics);
            if (step == null) {
                return false;
            }
            sequence.add(step);
        }

        int loops = 1;
        YamlEntry loopsEntry = assembly.entry("loops").orElse(null);
        if (loopsEntry != null) {
            if (loopsEntry.value() instanceof YamlScalar scalar && scalar.value() instanceof Number number) {
                loops = number.intValue();
            } else {
                diagnostics.add(Diagnostic.error("UY004", loopsEntry.value().span(), "`loops` 必须是整数"));
                return false;
            }
        }

        List<Object> results = new ArrayList<>();
        YamlEntry resultsEntry = assembly.entry("results").orElse(null);
        if (resultsEntry == null) {
            results.add(stackResult(id));
        } else if (resultsEntry.value() instanceof YamlSeq seq) {
            for (YamlNode node : seq.items()) {
                Object result = assemblyResult(node);
                if (result == null) {
                    diagnostics.add(Diagnostic.error("UY004", node.span(),
                            "`results` 的每一项必须是 id 或 {item: ..., chance: ...}"));
                    return false;
                }
                results.add(result);
            }
        } else {
            diagnostics.add(Diagnostic.error("UY004", resultsEntry.value().span(), "`results` 必须是列表"));
            return false;
        }
        if (results.isEmpty()) {
            results.add(stackResult(id));
        }

        json.put("type", "create:sequenced_assembly");
        json.put("ingredient", stack(input));
        json.put("transitional_item", stackResult(transitional));
        json.put("loops", loops);
        json.put("sequence", sequence);
        json.put("results", results);
        return true;
    }

    private static Map<String, Object> step(YamlNode node, String transitional,
                                             List<Diagnostic> diagnostics) {
        if (!(node instanceof YamlMap step) || step.entries().size() != 1) {
            diagnostics.add(Diagnostic.error("UY004", node.span(),
                    "`steps` 的每一项必须是只含一个键的映射，例如 `- pressing: {}`"));
            return null;
        }
        YamlEntry typeEntry = step.entries().get(0);
        String stepType = typeEntry.key();
        YamlMap options = typeEntry.value() instanceof YamlMap map ? map : new YamlMap(List.of(), typeEntry.keySpan());

        List<Object> ingredients = new ArrayList<>();
        ingredients.add(stack(transitional));

        if (stepType.equals("deploying")) {
            for (YamlEntry option : options.entries()) {
                if (option.key().equals("with") || option.key().equals("item") || option.key().equals("tag")) {
                    YamlNode value = option.value();
                    if (value instanceof YamlSeq seq) {
                        for (YamlNode item : seq.items()) {
                            ingredients.add(ingredient(item));
                        }
                    } else {
                        ingredients.add(ingredient(value));
                    }
                }
            }
            if (ingredients.size() < 2) {
                diagnostics.add(Diagnostic.error("UY003", typeEntry.value().span(),
                        "`deploying` 需要 `with`（要贴上去的物品）"));
                return null;
            }
        } else if (stepType.equals("filling") || stepType.equals("emptying") || stepType.equals("spouting")) {
            YamlEntry fluidEntry = options.entry("fluid").orElse(null);
            if (fluidEntry == null) {
                diagnostics.add(Diagnostic.error("UY003", typeEntry.value().span(),
                        "`" + stepType + "` 需要 `fluid`（以及可选的 amount）"));
                return null;
            }
            String fluid = stringValue(fluidEntry.value());
            if (fluid == null || !fluid.contains(":")) {
                diagnostics.add(Diagnostic.error("UY004", fluidEntry.value().span(), "`fluid` 必须是流体 id"));
                return null;
            }
            int amount = 1000;
            YamlEntry amountEntry = options.entry("amount").orElse(null);
            if (amountEntry != null) {
                if (amountEntry.value() instanceof YamlScalar scalar && scalar.value() instanceof Number number) {
                    amount = number.intValue();
                } else {
                    diagnostics.add(Diagnostic.error("UY004", amountEntry.value().span(), "`amount` 必须是整数"));
                    return null;
                }
            }
            Map<String, Object> fluidStack = new LinkedHashMap<>();
            fluidStack.put("type", "neoforge:single");
            fluidStack.put("fluid", fluid);
            fluidStack.put("amount", amount);
            ingredients.add(fluidStack);
        }

        Map<String, Object> stepJson = new LinkedHashMap<>();
        stepJson.put("type", "create:" + stepType);
        stepJson.put("ingredients", ingredients);
        stepJson.put("results", List.of(stackResult(transitional)));
        return stepJson;
    }

    private static Object assemblyResult(YamlNode node) {
        if (node instanceof YamlScalar scalar && scalar.value() instanceof String text) {
            return stackResult(text.startsWith("#") ? text.substring(1) : text);
        }
        if (node instanceof YamlMap map) {
            Map<String, Object> result = new LinkedHashMap<>();
            for (YamlEntry entry : map.entries()) {
                String key = entry.key().equals("item") ? "id" : entry.key();
                Object value = entry.value() instanceof YamlScalar scalar ? scalar.value() : null;
                result.put(key, value);
            }
            return result;
        }
        return null;
    }

    private static String requiredId(YamlMap map, String key, List<Diagnostic> diagnostics) {
        YamlEntry entry = map.entry(key).orElse(null);
        if (entry == null) {
            diagnostics.add(Diagnostic.error("UY003", map.span(), "序列装配缺少 `" + key + "`"));
            return null;
        }
        String value = stringValue(entry.value());
        if (value == null || !value.contains(":")) {
            diagnostics.add(Diagnostic.error("UY004", entry.value().span(), "`" + key + "` 必须是物品 id"));
            return null;
        }
        return value;
    }

    private static String stringValue(YamlNode node) {
        return node instanceof YamlScalar scalar && scalar.value() instanceof String text ? text : null;
    }
}
