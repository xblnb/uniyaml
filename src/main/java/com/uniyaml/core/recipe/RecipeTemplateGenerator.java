package com.uniyaml.core.recipe;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.uniyaml.core.contract.ContractLibrary;
import com.uniyaml.core.contract.JsonShape;
/** Generates fill-in recipe templates. */
public final class RecipeTemplateGenerator {

    private RecipeTemplateGenerator() {
    }

    public static List<String> bodyLines(String type, String indent, boolean snippet) {
        return bodyLines(type, indent, snippet, 1);
    }

    public static List<String> bodyLines(String type, String indent, boolean snippet, int start) {
        RecipeType builtin = RecipeSchemas.get(type);
        if (builtin.known()) {
            return builtinLines(builtin, indent, snippet, start);
        }
        ContractLibrary.Entry entry = ContractLibrary.INSTANCE.get(type).orElse(null);
        if (entry == null || entry.fields().isEmpty()) {
            return null;
        }
        if (entry.example().isEmpty()) {
            return null;
        }
        Map<String, Object> example = new LinkedHashMap<>(entry.example());
        example.remove("type");
        List<String> lines = new ArrayList<>();
        for (String line : com.uniyaml.core.JsonToYaml.recipeBody(example)) {
            lines.add(indent + line);
        }
        return lines;
    }

    private static List<String> builtinLines(RecipeType type, String indent, boolean snippet, int start) {
        List<String> lines = new ArrayList<>();
        int[] counter = {start};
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
                        + placeholder(ingredientDefault(field.name()), snippet, counter) + "}");
                case INGREDIENT_LIST -> {
                    lines.add(indent + field.name() + ":");
                    lines.add(indent + "  - " + placeholder("minecraft:cobblestone", snippet, counter));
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

    private static String ingredientDefault(String fieldName) {
        String lower = fieldName == null ? "" : fieldName.toLowerCase(java.util.Locale.ROOT);
        return lower.isEmpty() || lower.contains("ingredient") || lower.equals("input")
                || lower.equals("inputs") ? "minecraft:cobblestone" : "minecraft:stone";
    }

    private static String firstEnum(RecipeField field) {
        return field.enumValues().isEmpty() ? "misc" : field.enumValues().get(0);
    }

    public static String recipeYaml(String type, String id, boolean snippet) {
        List<String> body = bodyLines(type, "    ", snippet);
        StringBuilder text = new StringBuilder();
        text.append("# 配方模板：").append(type).append("\n");
        for (String line : summary(type).split("\n")) {
            text.append("# ").append(line).append('\n');
        }
        text.append("recipes:\n  ").append(id).append(":\n    type: ").append(type).append('\n');
        if (body != null) {
            for (String line : body) {
                text.append(line).append('\n');
            }
        }
        return text.toString();
    }

    public static String summary(String type) {
        RecipeType builtin = RecipeSchemas.get(type);
        List<String> fields;
        List<String> required;
        StringBuilder text = new StringBuilder();
        if (builtin.known()) {
            fields = builtin.fields().stream().map(RecipeField::name).toList();
            required = builtin.fields().stream().filter(RecipeField::required)
                    .map(RecipeField::name).toList();
        } else {
            ContractLibrary.Entry entry = ContractLibrary.INSTANCE.get(type).orElse(null);
            if (entry == null) {
                return "字段：未知（启动服务端后生成契约）";
            }
            fields = entry.fields().stream().map(ContractLibrary.Field::name).toList();
            required = entry.fields().stream().filter(ContractLibrary.Field::required)
                    .map(ContractLibrary.Field::name).toList();
        }
        text.append("字段 ").append(fields.size()).append("：").append(String.join(", ", fields));
        text.append('\n').append("必填：")
                .append(required.isEmpty() ? "无" : String.join(", ", required));
        RecipeGraph.Entry sample = sampleOf(type);
        if (sample == null) {
            text.append('\n').append("实例：无（启动服务端后生成）");
        } else {
            text.append('\n').append("实例：`").append(sample.id()).append('`');
            if (!sample.outputs().isEmpty()) {
                text.append(" → `").append(String.join("`, `",
                        sample.outputs().stream().limit(3).toList())).append('`');
            }
        }
        return text.toString();
    }

    private static RecipeGraph.Entry sampleOf(String type) {
        for (RecipeGraph.Entry entry : com.uniyaml.core.topology.TopologyBaseline.INSTANCE.entries()) {
            if (type.equals(entry.type())) {
                return entry;
            }
        }
        return null;
    }

    public static String sampleId(String type) {
        RecipeGraph.Entry entry = sampleOf(type);
        return entry == null ? null : entry.id();
    }

    public static String documentation(String type) {
        StringBuilder text = new StringBuilder();
        text.append("**").append(type).append("**\n\n");
        text.append("| 项 | 值 |\n| --- | --- |\n");
        text.append("| 字段 | ").append(String.join(", ", fieldNames(type))).append(" |\n");
        text.append("| 必填 | ").append(String.join(", ",
                requiredFields(type))).append(" |\n");
        RecipeGraph.Entry sample = sampleOf(type);
        if (sample != null) {
            text.append("| 实例 | `").append(sample.id()).append('`');
            if (!sample.outputs().isEmpty()) {
                text.append(" → `").append(String.join("`, `",
                        sample.outputs().stream().limit(3).toList())).append('`');
            }
            text.append(" |\n");
        }
        String yaml = recipeYaml(type, "uniyaml:new_recipe", false)
                .replaceFirst("^(?:#[^\\n]*\\n)+", "");
        text.append("\n```yaml\n").append(yaml).append("```");
        RecipeType builtin = RecipeSchemas.get(type);
        if (builtin.known()) {
            text.append("\n\n字段说明：\n");
            for (RecipeField field : builtin.fields()) {
                text.append("- `").append(field.name()).append("`：")
                        .append(field.doc().isBlank() ? field.kind().label() : field.doc())
                        .append('\n');
            }
        }
        return text.toString();
    }

    private static List<String> requiredFields(String type) {
        RecipeType builtin = RecipeSchemas.get(type);
        if (builtin.known()) {
            return builtin.fields().stream().filter(RecipeField::required)
                    .map(RecipeField::name).toList();
        }
        return ContractLibrary.INSTANCE.get(type)
                .map(entry -> entry.fields().stream().filter(ContractLibrary.Field::required)
                        .map(ContractLibrary.Field::name).toList())
                .orElse(List.of());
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
            element.put("item", placeholder(ingredientDefault(fieldName), snippet, counter));
            if (keys.contains("count")) {
                element.put("count", placeholder("1", snippet, counter));
            }
        } else if (keys.contains("id")) {
            // amount without count means a fluid; otherwise an item.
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
