package com.uniyaml.core;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/** Deterministic JSON serialization (sorted keys). */
public final class JsonCanonical {

    private JsonCanonical() {
    }

    public static String write(Object value) {
        StringBuilder out = new StringBuilder();
        write(value, 0, out);
        return out.toString();
    }

    private static void write(Object value, int indent, StringBuilder out) {
        if (value instanceof Map<?, ?> map) {
            writeObject(map, indent, out);
        } else if (value instanceof Collection<?> collection) {
            writeArray(collection, indent, out);
        } else if (value instanceof String text) {
            out.append(JsonWriter.quote(text));
        } else if (value instanceof Number || value instanceof Boolean) {
            out.append(value);
        } else if (value == null) {
            out.append("null");
        } else {
            out.append(JsonWriter.quote(String.valueOf(value)));
        }
    }

    private static void writeObject(Map<?, ?> map, int indent, StringBuilder out) {
        if (map.isEmpty()) {
            out.append("{}");
            return;
        }
        List<String> keys = map.keySet().stream().map(String::valueOf).sorted().toList();

        out.append("{\n");
        for (int i = 0; i < keys.size(); i++) {
            String key = keys.get(i);
            out.append("  ".repeat(indent + 1)).append(JsonWriter.quote(key)).append(": ");
            write(map.get(key), indent + 1, out);
            if (i < keys.size() - 1) {
                out.append(',');
            }
            out.append('\n');
        }
        out.append("  ".repeat(indent)).append('}');
    }

    private static void writeArray(Collection<?> values, int indent, StringBuilder out) {
        if (values.isEmpty()) {
            out.append("[]");
            return;
        }
        out.append("[\n");
        int i = 0;
        for (Object value : values) {
            out.append("  ".repeat(indent + 1));
            write(value, indent + 1, out);
            if (++i < values.size()) {
                out.append(',');
            }
            out.append('\n');
        }
        out.append("  ".repeat(indent)).append(']');
    }
}
