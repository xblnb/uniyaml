package com.uniyaml.core;

import java.util.List;

/** A directive contract: value kind, fields and docs. */
public record Directive(String id, ValueKind kind, List<FieldSpec> fields, String doc, String example) {

    public static Directive scalar(String id, ValueKind kind, String doc, String example) {
        return new Directive(id, kind, List.of(), Docs.tr(doc), DocsMsg.msg(example));
    }

    public static Directive mapping(String id, List<FieldSpec> fields, String doc, String example) {
        return new Directive(id, ValueKind.MAP, List.copyOf(fields), Docs.tr(doc), DocsMsg.msg(example));
    }

    public List<String> fieldNames() {
        return fields.stream().map(FieldSpec::name).toList();
    }
}
