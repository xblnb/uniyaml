package com.uniyaml.core.event;

/** 表达式里的值类型。只有三种，够用且好报错。 */
public enum ExprType {
    NUMBER("数字"),
    BOOLEAN("布尔值"),
    STRING("字符串");

    private final String label;

    ExprType(String label) {
        this.label = label;
    }

    public String label() {
        return com.uniyaml.core.Docs.tr(label);
    }
}
