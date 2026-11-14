package com.uniyaml.core;

import java.util.List;

/** 映射型指令里的一个字段。 */
public record FieldSpec(String name, ValueKind kind, boolean required, List<String> enumValues, String doc) {

    public static FieldSpec required(String name, ValueKind kind, String doc) {
        return new FieldSpec(name, kind, true, List.of(), doc);
    }

    public static FieldSpec optional(String name, ValueKind kind, String doc) {
        return new FieldSpec(name, kind, false, List.of(), doc);
    }

    public static FieldSpec optionalEnum(String name, List<String> values, String doc) {
        return new FieldSpec(name, ValueKind.ENUM, false, List.copyOf(values), doc);
    }

    public static FieldSpec requiredEnum(String name, List<String> values, String doc) {
        return new FieldSpec(name, ValueKind.ENUM, true, List.copyOf(values), doc);
    }
}
