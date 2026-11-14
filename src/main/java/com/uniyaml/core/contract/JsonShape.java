package com.uniyaml.core.contract;

/** 探测出来的 JSON 形状。只区分到"能据此构造值"的粒度。 */
public enum JsonShape {
    STRING("字符串"),
    NUMBER("数字"),
    BOOLEAN("布尔值"),
    ARRAY("数组"),
    OBJECT("对象");

    private final String label;

    JsonShape(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public static JsonShape of(Object value) {
        if (value instanceof String) {
            return STRING;
        }
        if (value instanceof Number) {
            return NUMBER;
        }
        if (value instanceof Boolean) {
            return BOOLEAN;
        }
        if (value instanceof java.util.List<?>) {
            return ARRAY;
        }
        return OBJECT;
    }
}
