package com.uniyaml.core.recipe;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.uniyaml.core.contract.ContractLibrary;
import com.uniyaml.core.contract.JsonShape;
/**
 * 从契约自动生成"可以照着填"的配方模板。
 *
 * <p>契约里已经有字段名、形状、必填性和元素键（{@code x-element-keys}）——这些足够拼出一份
 * 结构正确的 YAML。命令行为每个已探测到的模组类型写一份模板；编辑器里则用同一套逻辑
 * 在 `type:` 下面提供"补全字段"的 snippet。</p>
 */
public final class RecipeTemplateGenerator {

    private RecipeTemplateGenerator() {
    }

    /** 配方体（不含 recipes: 和 id），每行带 indent。 */
    public static List<String> bodyLines(String type, String indent, boolean snippet) {
        RecipeType builtin = RecipeSchemas.get(type);
        if (builtin.known()) {
            return builtinLines(builtin, indent, snippet);
        }
        ContractLibrary.Entry entry = ContractLibrary.INSTANCE.get(type).orElse(null);
        if (entry == null || entry.fields().isEmpty()) {
            return null;
        }
        List<String> lines = new ArrayList<>();
        int[] counter = {1};
        List<ContractLibrary.Field> fields = new ArrayList<>(entry.fields());
        fields.sort((a, b) -> Boolean.compare(b.required(), a.required()));

        int emitted = 0;
        for (ContractLibrary.Field field : fields) {
            if (!field.required() && emitted >= 6) {
                continue;
            }
            emitField(lines, indent, field.name(), field.shape(), field.elementKeys(), snippet, counter);
            emitted++;
        }
        return lines;
    }

    /** 内置类型按 schema 的领域类型生成，保证一生成就能通过校验。 */
    private static List<String> builtinLines(RecipeType type, String indent, boolean snippet) {
        List<String> lines = new ArrayList<>();
        int[] counter = {1};
        for (RecipeField field : type.fields()) {
            switch (field.kind()) {
                case PATTERN -> {
                    lines.add(indent + "grid: |");
                    for (int row = 0; row < 3; row++) {
                        lines.add(indent + "  " + placeholder("XXX", snippet, counter));
                    }
                }
                case KEY_MAP -> {
                    lines.add(indent + "key:");
                    lines.add(indent + "  X: " + placeholder("minecraft:stone", snippet, counter));
                }
                case ITEM_STACK -> lines.add(indent + field.name() + ": {item: "
                        + placeholder("minecraft:stone", snippet, counter) + ", count: "
                        + placeholder("1", snippet, counter) + "}");
                case INGREDIENT -> lines.add(indent + field.name() + ": {item: "
                        + placeholder("minecraft:stone", snippet, counter) + "}");
                case INGREDIENT_LIST -> {
                    lines.add(indent + field.name() + ":");
                    lines.add(indent + "  - " + placeholder("minecraft:stone", snippet, counter));
                }
                case ENUM -> lines.add(indent + field.name() + ": "
                        + placeholder(firstEnum(field), snippet, counter));
                case INT -> lines.add(indent + field.name() + ": "
                        + placeholder(example(field.name(), JsonShape.NUMBER), snippet, counter));
                case FLOAT -> lines.add(indent + field.name() + ": "
                        + placeholder(example(field.name(), JsonShape.NUMBER), snippet, counter));
                case BOOL -> lines.add(indent + field.name() + ": true");
                default -> lines.add(indent + field.name() + ": "
                        + placeholder(example(field.name(), JsonShape.STRING), snippet, counter));
            }
        }
        return lines;
    }

    private static String firstEnum(RecipeField field) {
        return field.enumValues().isEmpty() ? "misc" : field.enumValues().get(0);
    }

    /** 完整配方（含 recipes: 与 id），用于命令行导出。 */
    public static String recipeYaml(String type, String id, boolean snippet) {
        List<String> body = bodyLines(type, "    ", snippet);
        StringBuilder text = new StringBuilder();
        text.append("# 自动生成：").append(type).append("\n");
        text.append("# 契约字段: ").append(String.join(", ", fieldNames(type))).append("\n");
        text.append("recipes:\n  ").append(id).append(":\n    type: ").append(type).append('\n');
        if (body != null) {
            for (String line : body) {
                text.append(line).append('\n');
            }
        }
        return text.toString();
    }

    public static List<String> fieldNames(String type) {
        RecipeType builtin = RecipeSchemas.get(type);
        if (builtin.known()) {
            return builtin.fields().stream().map(RecipeField::name).toList();
        }
        return ContractLibrary.INSTANCE.get(type)
                .map(entry -> entry.fields().stream().map(ContractLibrary.Field::name).toList())
                .orElse(List.of());
    }

    private static void emitField(List<String> lines, String indent, String name, JsonShape shape,
                                  List<String> elementKeys, boolean snippet, int[] counter) {
        switch (shape) {
            case ARRAY -> {
                lines.add(indent + name + ":");
                if (elementKeys != null && !elementKeys.isEmpty()) {
                    Map<String, String> element = element(name, elementKeys, snippet, counter);
                    boolean first = true;
                    for (Map.Entry<String, String> entry : element.entrySet()) {
                        lines.add(indent + (first ? "  - " : "    ") + entry.getKey() + ": " + entry.getValue());
                        first = false;
                    }
                } else {
                    lines.add(indent + "  - " + placeholder("minecraft:stone", snippet, counter));
                }
            }
            case OBJECT -> lines.add(indent + name + ": {}");
            default -> lines.add(indent + name + ": "
                    + placeholder(example(name, shape), snippet, counter));
        }
    }

    /** 一个数组元素：按 x-element-keys 选最像"常见写法"的字段组合。 */
    private static Map<String, String> element(String fieldName, List<String> keys, boolean snippet,
                                               int[] counter) {
        Map<String, String> element = new LinkedHashMap<>();
        boolean fluidField = fieldName.toLowerCase().contains("fluid");
        if (keys.contains("fluid") && (fluidField || !keys.contains("item"))) {
            element.put("type", "neoforge:single");
            element.put("fluid", placeholder("minecraft:water", snippet, counter));
            if (keys.contains("amount")) {
                element.put("amount", placeholder("1000", snippet, counter));
            }
        } else if (keys.contains("item")) {
            element.put("item", placeholder("minecraft:stone", snippet, counter));
            if (keys.contains("count")) {
                element.put("count", placeholder("1", snippet, counter));
            }
        } else if (keys.contains("id")) {
            // 结果既可能是物品（count）也可能是流体（amount）：
            // 只有 amount 没有 count 时按流体写，否则按物品写
            if (keys.contains("amount") && !keys.contains("count")) {
                element.put("id", placeholder("minecraft:water", snippet, counter));
                element.put("amount", placeholder("1000", snippet, counter));
            } else {
                element.put("id", placeholder("minecraft:stone", snippet, counter));
                if (keys.contains("count")) {
                    element.put("count", placeholder("1", snippet, counter));
                }
            }
        } else if (keys.contains("tag")) {
            element.put("tag", placeholder("minecraft:planks", snippet, counter));
        } else {
            element.put(keys.get(0), placeholder(example(keys.get(0), JsonShape.STRING), snippet, counter));
        }
        return element;
    }

    private static String example(String name, JsonShape shape) {
        String lower = name.toLowerCase();
        if (lower.contains("fluid")) {
            return "minecraft:water";
        }
        if (lower.contains("chance")) {
            return "1.0";
        }
        if (lower.contains("amount")) {
            return "1000";
        }
        if (lower.contains("count") || lower.contains("loops")) {
            return "1";
        }
        if (lower.contains("time") || lower.contains("duration") || lower.contains("ticks")) {
            return "100";
        }
        if (lower.equals("type") || lower.endsWith("_type")) {
            return "neoforge:single";
        }
        return switch (shape) {
            case STRING -> "minecraft:stone";
            case NUMBER -> "1";
            case BOOLEAN -> "true";
            default -> "{}";
        };
    }

    private static String placeholder(String value, boolean snippet, int[] counter) {
        return snippet ? "${" + counter[0]++ + ":" + value + "}" : value;
    }
}
