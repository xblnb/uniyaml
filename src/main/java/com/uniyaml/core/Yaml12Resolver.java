package com.uniyaml.core;

import org.yaml.snakeyaml.nodes.Tag;
import org.yaml.snakeyaml.resolver.Resolver;

/**
 * YAML 1.2 core schema 的标量解析规则（与 js-yaml 默认行为对齐的主要部分）。
 *
 * <p>SnakeYAML 默认是 YAML 1.1：{@code yes/on} 会变布尔、{@code 012} 会按八进制。
 * 这里只保留 1.2 core 的规则：</p>
 * <ul>
 *   <li>布尔只有 {@code true/false}（大小写变体）；</li>
 *   <li>十进制 {@code 012} = 12；八进制必须 {@code 0o12}；十六进制 {@code 0x10}；</li>
 *   <li>{@code ~}/{@code null}/空 仍是 null；</li>
 *   <li>保留 {@code <<} 合并键与时间戳（js-yaml 默认 schema 也支持）。</li>
 * </ul>
 */
public final class Yaml12Resolver extends Resolver {

    private static final java.util.regex.Pattern BOOL_12 =
            java.util.regex.Pattern.compile("^(?:true|True|TRUE|false|False|FALSE)$");
    private static final java.util.regex.Pattern INT_12 = java.util.regex.Pattern.compile(
            "^(?:[-+]?(?:0|[1-9][0-9]*)|0o[0-7]+|0x[0-9a-fA-F]+)$");
    private static final java.util.regex.Pattern FLOAT_12 = java.util.regex.Pattern.compile(
            "^(?:[-+]?(?:\\.[0-9]+|[0-9]+(?:\\.[0-9]*)?)(?:[eE][-+]?[0-9]+)?"
                    + "|[-+]?\\.(?:inf|Inf|INF)|\\.(?:nan|NaN|NAN))$");

    @Override
    protected void addImplicitResolvers() {
        addImplicitResolver(Tag.BOOL, BOOL_12, "tTfF");
        addImplicitResolver(Tag.INT, INT_12, "-+0123456789");
        addImplicitResolver(Tag.FLOAT, FLOAT_12, "-+0123456789.");
        addImplicitResolver(Tag.MERGE, MERGE, "<");
        addImplicitResolver(Tag.NULL, NULL, "~nN\0");
        addImplicitResolver(Tag.NULL, EMPTY, null);
        // js-yaml 默认 schema 会把 ISO 日期解析为 Date；保持这一行为
        addImplicitResolver(Tag.TIMESTAMP, TIMESTAMP, "0123456789");
    }
}
