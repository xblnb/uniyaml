package com.uniyaml.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import com.uniyaml.core.event.ActionRegistry;
import com.uniyaml.core.event.EventRegistry;
import com.uniyaml.core.recipe.RecipeSchemas;
import com.uniyaml.core.recipe.RecipeType;

/** Generates the JSON Schema used by editors. */
public final class SchemaGenerator {

    private SchemaGenerator() {
    }

    public static Map<String, Object> schemaOf(DirectiveRegistry registry) {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("$schema", "https://json-schema.org/draft/2020-12/schema");
        root.put("$id", "https://uniyaml.dev/schema/script.schema.json");
        root.put("title", com.uniyaml.core.Docs.fmt("UniYAML 脚本", "UniYAML scripts"));
        root.put("description", com.uniyaml.core.Docs.fmt("config/uniyaml/scripts 下的脚本文件格式", "Script file format under config/uniyaml/scripts"));
        root.put("type", "object");
        root.put("additionalProperties", false);
        root.put("patternProperties", Map.of("^(_|x-)", Map.of()));

        Map<String, Object> properties = new LinkedHashMap<>();
        for (Directive directive : registry.all()) {
            properties.put(directive.id(), directiveSchema(directive));
        }
        root.put("properties", properties);
        return root;
    }

    public static String toJson(DirectiveRegistry registry) {
        return JsonWriter.write(schemaOf(registry));
    }

    private static Map<String, Object> directiveSchema(Directive directive) {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("description", directive.doc());

        if (directive.kind() == ValueKind.MAP) {
            schema.put("type", "object");
            schema.put("additionalProperties", false);

            List<String> required = directive.fields().stream()
                    .filter(FieldSpec::required)
                    .map(FieldSpec::name)
                    .toList();
            if (!required.isEmpty()) {
                schema.put("required", required);
            }

            Map<String, Object> properties = new LinkedHashMap<>();
            for (FieldSpec field : directive.fields()) {
                properties.put(field.name(), fieldSchema(field));
            }
            schema.put("properties", properties);
        } else {
            schema.putAll(kindSchema(directive.kind()));
        }

        if (directive.example() != null && !directive.example().isBlank()) {
            schema.put("x-example", directive.example());
        }
        return schema;
    }

    private static Map<String, Object> fieldSchema(FieldSpec field) {
        Map<String, Object> schema = new LinkedHashMap<>();
        if (field.doc() != null && !field.doc().isBlank()) {
            schema.put("description", field.doc());
        }
        schema.putAll(kindSchema(field.kind(), field.enumValues()));
        return schema;
    }

    private static Map<String, Object> kindSchema(ValueKind kind) {
        return kindSchema(kind, List.of());
    }

    private static Map<String, Object> kindSchema(ValueKind kind, Collection<String> enumValues) {
        Map<String, Object> schema = new LinkedHashMap<>();
        switch (kind) {
            case STRING -> schema.put("type", "string");
            case STRING_OR_STRING_LIST -> {
                Map<String, Object> asList = new LinkedHashMap<>();
                asList.put("type", "array");
                asList.put("items", Map.of("type", "string"));
                schema.put("oneOf", List.of(Map.of("type", "string"), asList));
            }
            case INT -> schema.put("type", "integer");
            case FLOAT -> schema.put("type", "number");
            case BOOL -> schema.put("type", "boolean");
            case ENUM -> {
                schema.put("type", "string");
                schema.put("enum", new ArrayList<>(enumValues));
            }
            case LIST -> {
                schema.put("type", "array");
                schema.put("items", Map.of());
            }
            case MAP -> {
                schema.put("type", "object");
                schema.put("additionalProperties", true);
            }
            case RECIPES -> {
                schema.put("type", "object");
                schema.put("description", com.uniyaml.core.Docs.fmt("键是配方 id，值是 type + 字段", "Keys are recipe ids; values are type + fields"));

                Map<String, Object> recipe = new LinkedHashMap<>();
                recipe.put("type", "object");
                recipe.put("additionalProperties", true);
                recipe.put("x-recipe-types", RecipeSchemas.all().stream().map(RecipeType::id).toList());
                schema.put("additionalProperties", recipe);
            }
            case DATAPACK -> {
                schema.put("type", "object");
                schema.put("description", com.uniyaml.core.Docs.fmt("键是 data/ 或 assets/ 下的 .json 路径，值是任意 JSON（YAML 写法）", "Keys are .json paths under data/ or assets/; values are arbitrary JSON written as YAML"));
                schema.put("additionalProperties", Map.of("type", "object"));
                schema.put("propertyNames", Map.of("pattern", "^(data|assets)/[a-z0-9_.-]+/.+\\.json$"));
            }
            case ITEMS, BLOCKS -> {
                schema.put("type", "object");
                schema.put("description", kind == ValueKind.ITEMS
                        ? com.uniyaml.core.Docs.fmt("键是物品 id，值是 model/texture/stack/rarity/lang/tags", "Keys are item ids; values are model/texture/stack/rarity/lang/tags")
                        : com.uniyaml.core.Docs.fmt("键是方块 id，值是 model/texture/model_type/lang/tags/item_tags", "Keys are block ids; values are model/texture/model_type/lang/tags/item_tags"));
                schema.put("additionalProperties", Map.of("type", "object"));
                schema.put("propertyNames", Map.of("pattern", "^[a-z0-9_.-]+:[a-z0-9_./-]+$"));
            }
            case EVENT -> {
                Map<String, Object> single = new LinkedHashMap<>();
                single.put("type", "object");
                single.put("additionalProperties", false);
                single.put("required", List.of("event", "do"));

                Map<String, Object> properties = new LinkedHashMap<>();
                properties.put("event", Map.of("type", "string", "enum", new ArrayList<>(EventRegistry.ids())));
                properties.put("when", Map.of("type", "array", "items", Map.of("type", "string")));
                properties.put("do", Map.of("type", "array", "items", Map.of("type", "object")));
                single.put("properties", properties);
                single.put("description", com.uniyaml.core.Docs.fmt("可用事件: ", "Events: ") + String.join(", ", EventRegistry.ids())
                        + com.uniyaml.core.Docs.fmt("；可用动作: ", "; actions: ") + String.join(", ", ActionRegistry.ids()));

                schema.put("oneOf", List.of(single, Map.of("type", "array", "items", single)));
            }
            case ANY -> {
            }
            case LOOT -> {
                schema.put("type", "object");
                schema.put("description", com.uniyaml.core.Docs.fmt("键是战利品表 id；不带 `/` 视为方块掉落，带 `/` 视为完整表路径", "Keys are loot table ids; without `/` it is a block drop, with `/` it is a full table path"));
                schema.put("additionalProperties", Map.of("type", "object"));
                schema.put("propertyNames", Map.of("pattern", "^[a-z0-9_.-]+:[a-z0-9_./-]+$"));
            }
            case WORLDGEN -> {
                schema.put("type", "object");
                schema.put("description", com.uniyaml.core.Docs.fmt("键是世界生成特征 id；生成 configured_feature、placed_feature 与 biome_modifier", "Keys are worldgen feature ids; generates configured_feature, placed_feature and biome_modifier"));
                schema.put("additionalProperties", Map.of("type", "object"));
                schema.put("propertyNames", Map.of("pattern", "^[a-z0-9_.-]+:[a-z0-9_./-]+$"));
            }
            case STRUCTURES -> {
                Map<String, Object> properties = new LinkedHashMap<>();
                properties.put("controller", Map.of("type", "string",
                        "description", com.uniyaml.core.Docs.fmt("控制方块 id：右键它时检测图案", "Controller block id: using it checks the pattern")));
                properties.put("layers", Map.of("type", "array", "items", Map.of("type", "string"),
                        "description", com.uniyaml.core.Docs.fmt("每层一个字符串；层内每行是 z 方向一行，每个字符是 x 方向一格", "One string per layer; its lines are z rows, its characters are x cells")));
                properties.put("palette", Map.of("type", "object",
                        "description", com.uniyaml.core.Docs.fmt("字符 -> 方块 id / #标签 / air / any / {block, states}", "Character to block id / #tag / air / any / {block, states}"),
                        "additionalProperties", Map.of("oneOf", java.util.List.of(
                                Map.of("type", "string"),
                                Map.of("type", "object", "additionalProperties", true)))));
                properties.put("anchor", Map.of("type", "array", "items", Map.of("type", "integer"),
                        "minItems", 3, "maxItems", 3,
                        "description", com.uniyaml.core.Docs.fmt("控制方块在图案中的位置 [x, y, z]，从 0 开始", "Controller position inside the pattern, [x, y, z], zero based")));
                properties.put("mirror", Map.of("type", "boolean"));
                properties.put("rotate", Map.of("type", "boolean"));

                Map<String, Object> single = new LinkedHashMap<>();
                single.put("type", "object");
                single.put("additionalProperties", false);
                single.put("required", java.util.List.of("controller", "layers", "palette"));
                single.put("properties", properties);

                schema.put("type", "object");
                schema.put("description", com.uniyaml.core.Docs.fmt("键是结构 id；值是 controller / layers / palette / anchor / mirror / rotate", "Keys are structure ids; values are controller / layers / palette / anchor / mirror / rotate"));
                schema.put("additionalProperties", single);
                schema.put("propertyNames", Map.of("pattern", "^[a-z0-9_.-]+:[a-z0-9_./-]+$"));
            }
            case STRUCTURE_PATCHES -> {
                Map<String, Object> properties = new LinkedHashMap<>();
                properties.put("id", Map.of("type", "string"));
                properties.put("controller", Map.of("type", "string"));
                properties.put("layers", Map.of("type", "array", "items", Map.of("type", "string")));
                properties.put("palette", Map.of("type", "object", "additionalProperties", true));
                properties.put("anchor", Map.of("type", "array", "items", Map.of("type", "integer"),
                        "minItems", 3, "maxItems", 3));
                properties.put("mirror", Map.of("type", "boolean"));
                properties.put("rotate", Map.of("type", "boolean"));

                Map<String, Object> single = new LinkedHashMap<>();
                single.put("type", "object");
                single.put("additionalProperties", false);
                single.put("required", java.util.List.of("id"));
                single.put("properties", properties);

                schema.put("type", "array");
                schema.put("items", single);
            }
            case ITEM_PATCHES -> {
                Map<String, Object> food = new LinkedHashMap<>();
                food.put("type", "object");
                food.put("additionalProperties", false);
                food.put("properties", Map.of(
                        "nutrition", Map.of("type", "integer", "minimum", 0, "maximum", 20),
                        "saturation", Map.of("type", "number", "minimum", 0, "maximum", 20),
                        "always_edible", Map.of("type", "boolean"),
                        "fast_to_eat", Map.of("type", "boolean")));

                Map<String, Object> patch = new LinkedHashMap<>();
                patch.put("max_stack_size", Map.of("type", "integer", "minimum", 1, "maximum", 99));
                patch.put("max_damage", Map.of("type", "integer", "minimum", 1, "maximum", 1000000));
                patch.put("rarity", Map.of("type", "string",
                        "enum", java.util.List.of("common", "uncommon", "rare", "epic")));
                patch.put("fire_resistant", Map.of("type", "boolean"));
                patch.put("glint", Map.of("type", "boolean"));
                patch.put("food", food);

                Map<String, Object> single = new LinkedHashMap<>();
                single.put("type", "object");
                single.put("additionalProperties", false);
                single.put("properties", patch);

                schema.put("type", "object");
                schema.put("description", com.uniyaml.core.Docs.fmt(
                        "键是物品 id 或 #标签；值是覆盖的数据组件（只在 NeoForge 上生效）",
                        "Keys are item ids or #tags; values are data components to override (NeoForge only)"));
                schema.put("additionalProperties", single);
                schema.put("propertyNames", Map.of("pattern", "^#?[a-z0-9_.-]+:[a-z0-9_./-]+$"));
            }
        }
        return schema;
    }

    public static String describe(DirectiveRegistry registry) {
        return registry.all().stream()
                .map(directive -> "  " + directive.id() + "  —  " + directive.doc())
                .collect(Collectors.joining("\n"));
    }
}
