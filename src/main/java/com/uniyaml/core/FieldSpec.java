package com.uniyaml.core;

import java.util.List;

/** One field of a mapping directive. */
public record FieldSpec(String name, ValueKind kind, boolean required, List<String> enumValues, String doc) {

    public static FieldSpec required(String name, ValueKind kind, String doc) {
        return new FieldSpec(name, kind, true, List.of(), Docs.tr(doc));
    }

    public static FieldSpec optional(String name, ValueKind kind, String doc) {
        return new FieldSpec(name, kind, false, List.of(), Docs.tr(doc));
    }

    public static FieldSpec optionalEnum(String name, List<String> values, String doc) {
        return new FieldSpec(name, ValueKind.ENUM, false, List.copyOf(values), Docs.tr(doc));
    }

    public static FieldSpec requiredEnum(String name, List<String> values, String doc) {
        return new FieldSpec(name, ValueKind.ENUM, true, List.copyOf(values), Docs.tr(doc));
    }
}
