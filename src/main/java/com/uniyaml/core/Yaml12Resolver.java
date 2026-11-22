package com.uniyaml.core;

import org.yaml.snakeyaml.nodes.Tag;
import org.yaml.snakeyaml.resolver.Resolver;

/** YAML 1.2 scalar resolution (no implicit yes/on booleans). */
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
        addImplicitResolver(Tag.TIMESTAMP, TIMESTAMP, "0123456789");
    }
}
