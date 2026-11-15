package com.uniyaml.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 把数据包 JSON 写成块状 YAML（用于"用真实示例填充"）。
 *
 * <p>只处理配方里会出现的值：字符串、数字、布尔、列表、映射。字符串按需加引号，
 * 物品 id（{@code minecraft:stone}）保持不加引号。</p>
 */
public final class JsonToYaml {

    private JsonToYaml() {
    }

    /** 喂一个 JSON 对象，返回不带外层缩进的 YAML 行。 */
    public static List<String> lines(Object value) {
        List<String> out = new ArrayList<>();
        if (value instanceof Map<?, ?> map) {
            appendMap(out, map, 0);
        } else if (value instanceof List<?> list) {
            appendList(out, list, 0);
        } else {
            out.add(scalar(value));
        }
        return out;
    }

    /** 配方体：去掉 {@code type}，其余字段按 YAML 输出。 */
    public static List<String> recipeBody(Map<?, ?> json) {
        Map<Object, Object> copy = new LinkedHashMap<>(json);
        copy.remove("type");
        return lines(copy);
    }

    private static void appendMap(List<String> out, Map<?, ?> map, int indent) {
        String pad = " ".repeat(indent);
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            String key = String.valueOf(entry.getKey());
            Object value = entry.getValue();
            if (value instanceof Map<?, ?> nested && !nested.isEmpty()) {
                out.add(pad + key + ":");
                appendMap(out, nested, indent + 2);
            } else if (value instanceof List<?> list && !list.isEmpty()) {
                out.add(pad + key + ":");
                appendList(out, list, indent + 2);
            } else if (value instanceof Map<?, ?>) {
                out.add(pad + key + ": {}");
            } else if (value instanceof List<?>) {
                out.add(pad + key + ": []");
            } else {
                out.add(pad + key + ": " + scalar(value));
            }
        }
    }

    private static void appendList(List<String> out, List<?> list, int indent) {
        String pad = " ".repeat(indent);
        for (Object item : list) {
            if (item instanceof Map<?, ?> map && !map.isEmpty()) {
                List<String> sub = new ArrayList<>();
                appendMap(sub, map, 0);
                out.add(pad + "- " + sub.get(0));
                for (int i = 1; i < sub.size(); i++) {
                    out.add(pad + "  " + sub.get(i));
                }
            } else if (item instanceof List<?> nested && !nested.isEmpty()) {
                out.add(pad + "-");
                appendList(out, nested, indent + 2);
            } else {
                out.add(pad + "- " + scalar(item));
            }
        }
    }

    private static String scalar(Object value) {
        if (value == null) {
            return "null";
        }
        if (value instanceof Number || value instanceof Boolean) {
            return String.valueOf(value);
        }
        String text = String.valueOf(value);
        if (!needsQuote(text)) {
            return text;
        }
        return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    private static boolean needsQuote(String text) {
        if (text.isEmpty() || text.trim().length() != text.length()) {
            return true;
        }
        String lower = text.toLowerCase(java.util.Locale.ROOT);
        if (lower.equals("true") || lower.equals("false") || lower.equals("null")
                || lower.equals("~") || lower.equals("yes") || lower.equals("no")) {
            return true;
        }
        if (text.matches("-?\\d+(\\.\\d+)?([eE][-+]?\\d+)?")) {
            return true;
        }
        if (text.contains("\n") || text.contains(": ") || text.contains(" #")) {
            return true;
        }
        return "-?:,[]{}#&*!|>'\"%@`".indexOf(text.charAt(0)) >= 0;
    }
}
