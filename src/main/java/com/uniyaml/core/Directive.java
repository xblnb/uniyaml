package com.uniyaml.core;

import java.util.List;

/**
 * 一个指令的契约：值形状 + 字段表 + 文档。
 *
 * <p>这份定义同时驱动：运行时校验、IDE 补全用的 JSON Schema、`/uniyaml docs`、
 * 以及错误信息里的"可用字段"提示。加一个指令只改这一处。</p>
 */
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
