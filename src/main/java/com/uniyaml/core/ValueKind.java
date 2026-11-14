package com.uniyaml.core;

/** 指令的值形状。校验、Schema 生成、文档都从这里派生，避免三处各写一遍。 */
public enum ValueKind {
    STRING("字符串"),
    STRING_OR_STRING_LIST("字符串或字符串列表"),
    INT("整数"),
    FLOAT("小数"),
    BOOL("布尔值"),
    ENUM("枚举"),
    LIST("列表"),
    MAP("映射"),
    ANY("任意值");

    private final String label;

    ValueKind(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
