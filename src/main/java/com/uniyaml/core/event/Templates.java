package com.uniyaml.core.event;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** Runtime `${...}` templates for actions and messages. */
public final class Templates {

    private Templates() {
    }

    public static boolean hasTemplate(String text) {
        return text != null && text.contains("${");
    }

    public static List<String> paths(String text) {
        List<String> result = new ArrayList<>();
        if (text == null) {
            return result;
        }
        int index = 0;
        while (true) {
            int start = text.indexOf("${", index);
            if (start < 0) {
                return result;
            }
            int end = text.indexOf('}', start + 2);
            if (end < 0) {
                return result;
            }
            String path = text.substring(start + 2, end).trim();
            if (!path.isEmpty()) {
                result.add(path);
            }
            index = end + 1;
        }
    }

    public static String render(String text, Function<String, Object> resolver) {
        if (!hasTemplate(text)) {
            return text;
        }

        StringBuilder out = new StringBuilder();
        int index = 0;
        while (true) {
            int start = text.indexOf("${", index);
            if (start < 0) {
                out.append(text, index, text.length());
                return out.toString();
            }
            out.append(text, index, start);

            int end = text.indexOf('}', start + 2);
            if (end < 0) {
                out.append(text, start, text.length());
                return out.toString();
            }

            String path = text.substring(start + 2, end).trim();
            out.append(format(resolver.apply(path)));
            index = end + 1;
        }
    }

    private static String format(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof Double number) {
            return number == Math.floor(number) ? String.valueOf(number.longValue()) : String.valueOf(number);
        }
        return String.valueOf(value);
    }
}
