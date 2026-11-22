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

/**
 * 从指令注册表生成 JSON Schema。
 *
 * <p>生成物写到 {@code config/uniyaml/uniyaml.schema.json}，脚本文件头部加一行
 * {@code # yaml-language-server: $schema=../uniyaml.schema.json}，VSCode / IDEA 的 YAML 插件
 * 就能补全指令名和字段、并标出未知键。</p>
 *
 * <p>schema 与校验器共用同一份 {@link Directive} 定义，不存在com.uniyaml.core.Docs.fmt("补全提示和实际校验不一致", "completion hints disagree with validation")的问题。</p>
 */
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
        // `_xxx` / `x-xxx` 是给锚点模板用的定义键，不是指令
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

                // 单个绑定或绑定列表都合法
                schema.put("oneOf", List.of(single, Map.of("type", "array", "items", single)));
            }
            case ANY -> {
                // 空 schema：任意值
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
        }
        return schema;
    }

    /** 便于命令行打印的指令一览。 */
    public static String describe(DirectiveRegistry registry) {
        return registry.all().stream()
                .map(directive -> "  " + directive.id() + "  —  " + directive.doc())
                .collect(Collectors.joining("\n"));
    }
}
