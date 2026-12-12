package com.uniyaml.core.function;

import com.uniyaml.core.Docs;

/** The value types a compile-time function can take and return. */
public enum ValueType {

    STRING("字符串", "string"),
    INT("整数", "int"),
    BOOL("布尔值", "bool"),
    STRING_LIST("字符串列表", "list of strings");

    private final String zh;
    private final String en;

    ValueType(String zh, String en) {
        this.zh = zh;
        this.en = en;
    }

    public String label() {
        return Docs.fmt(zh, en);
    }

    public boolean accepts(Object value) {
        return switch (this) {
            case STRING -> value instanceof String;
            case INT -> value instanceof Integer || value instanceof Long;
            case BOOL -> value instanceof Boolean;
            case STRING_LIST -> value instanceof java.util.List<?> list
                    && list.stream().allMatch(item -> item instanceof String);
        };
    }
}
