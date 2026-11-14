package com.uniyaml.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 从指令注册表生成 JSON Schema。
 *
 * <p>生成物写到 {@code config/uniyaml/uniyaml.schema.json}，脚本文件头部加一行
 * {@code # yaml-language-server: $schema=../uniyaml.schema.json}，VSCode / IDEA 的 YAML 插件
 * 就能补全指令名和字段、并标出未知键。</p>
 *
 * <p>schema 与校验器共用同一份 {@link Directive} 定义，不存在"补全提示和实际校验不一致"的问题。</p>
 */
public final class SchemaGenerator {

    private SchemaGenerator() {
    }

    public static Map<String, Object> schemaOf(DirectiveRegistry registry) {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("$schema", "https://json-schema.org/draft/2020-12/schema");
        root.put("$id", "https://uniyaml.dev/schema/script.schema.json");
        root.put("title", "UniYAML 脚本");
        root.put("description", "config/uniyaml/scripts 下的脚本文件格式");
        root.put("type", "object");
        root.put("additionalProperties", false);

        Map<String, Object> properties = new LinkedHashMap<>();
        for (Directive directive : registry.all()) {
            properties.put(directive.id(), directiveSchema(directive));
        }
        root.put("properties", properties);
        return root;
    }

    public static String toJson(DirectiveRegistry registry) {
        return Json.write(schemaOf(registry));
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
            case ANY -> {
                // 空 schema：任意值
            }
        }
        return schema;
    }

    /** 极小的 JSON 序列化器，避免为了一个 schema 引入 Jackson。 */
    static final class Json {

        private Json() {
        }

        static String write(Object value) {
            StringBuilder out = new StringBuilder();
            write(value, out, 0);
            return out.toString();
        }

        private static void write(Object value, StringBuilder out, int indent) {
            if (value instanceof Map<?, ?> map) {
                writeObject(map, out, indent);
            } else if (value instanceof Collection<?> collection) {
                writeArray(collection, out, indent);
            } else if (value instanceof String text) {
                out.append(quote(text));
            } else if (value instanceof Number || value instanceof Boolean) {
                out.append(value);
            } else if (value == null) {
                out.append("null");
            } else {
                out.append(quote(String.valueOf(value)));
            }
        }

        private static void writeObject(Map<?, ?> map, StringBuilder out, int indent) {
            if (map.isEmpty()) {
                out.append("{}");
                return;
            }
            out.append("{\n");
            int index = 0;
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                out.append("  ".repeat(indent + 1)).append(quote(String.valueOf(entry.getKey()))).append(": ");
                write(entry.getValue(), out, indent + 1);
                if (++index < map.size()) {
                    out.append(',');
                }
                out.append('\n');
            }
            out.append("  ".repeat(indent)).append('}');
        }

        private static void writeArray(Collection<?> values, StringBuilder out, int indent) {
            if (values.isEmpty()) {
                out.append("[]");
                return;
            }
            out.append("[\n");
            int index = 0;
            for (Object value : values) {
                out.append("  ".repeat(indent + 1));
                write(value, out, indent + 1);
                if (++index < values.size()) {
                    out.append(',');
                }
                out.append('\n');
            }
            out.append("  ".repeat(indent)).append(']');
        }

        static String quote(String text) {
            StringBuilder out = new StringBuilder(text.length() + 2).append('"');
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                switch (c) {
                    case '"' -> out.append("\\\"");
                    case '\\' -> out.append("\\\\");
                    case '\n' -> out.append("\\n");
                    case '\r' -> out.append("\\r");
                    case '\t' -> out.append("\\t");
                    default -> {
                        if (c < 0x20) {
                            out.append(String.format("\\u%04x", (int) c));
                        } else {
                            out.append(c);
                        }
                    }
                }
            }
            return out.append('"').toString();
        }
    }

    /** 便于命令行打印的指令一览。 */
    public static String describe(DirectiveRegistry registry) {
        return registry.all().stream()
                .map(directive -> "  " + directive.id() + "  —  " + directive.doc())
                .collect(Collectors.joining("\n"));
    }
}
