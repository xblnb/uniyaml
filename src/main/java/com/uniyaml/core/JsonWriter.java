package com.uniyaml.core;

import java.util.Collection;
import java.util.Map;

/**
 * 极小的 JSON 序列化器：只处理 Map / List / String / Number / Boolean / null。
 *
 * <p>不引入 Jackson 或 Gson——数据包 JSON 的结构完全由我们生成，没必要为此背一个依赖。</p>
 */
public final class JsonWriter {

    private JsonWriter() {
    }

    public static String write(Object value) {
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

    public static String quote(String text) {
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
