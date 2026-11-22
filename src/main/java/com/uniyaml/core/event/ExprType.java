package com.uniyaml.core.event;

/** Type of an expression value. */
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
