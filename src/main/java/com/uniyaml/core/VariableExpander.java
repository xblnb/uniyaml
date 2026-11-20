package com.uniyaml.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 变量插值：{@code ${NAME}}、{@code ${NAME:-default}}、{@code {{ NAME }}}、
 * {@code {{ NAME | default("...") }}}。
 *
 * <p>作用域是一个有序 {@code Map}：继承变量 < 文件内 {@code vars:} < 内置变量。
 * 变量值可以是数字/布尔/null；整串正好是一个占位符时保留类型，否则转字符串。</p>
 *
 * <p>{@code generate:} 子树在第一遍里跳过，因为那里的 {@code ${metal}} 是生成器
 * 局部变量，要等 GeneratorExpander 展开后再处理。</p>
 */
public final class VariableExpander {

    private static final Pattern PLACEHOLDER = Pattern.compile(
            "\\$\\{([A-Za-z_][A-Za-z0-9_.-]*)(?::-([^}]*))?\\}"
                    + "|\\{\\{\\s*([A-Za-z_][A-Za-z0-9_.-]*)"
                    + "(?:\\s*\\|\\s*default\\(\\s*[\"']?([^\"')]*)[\"']?\\s*\\))?\\s*\\}\\}");

    private VariableExpander() {
    }

    public static YamlNode expand(YamlNode node, Map<String, Object> variables,
                                  List<Diagnostic> diagnostics) {
        return expand(node, variables, diagnostics, false);
    }

    /** 第一遍：不要碰 generate 子树里的占位符。 */
    public static YamlNode expandSkippingGenerate(YamlNode node, Map<String, Object> variables,
                                                  List<Diagnostic> diagnostics) {
        return expand(node, variables, diagnostics, true);
    }

    private static YamlNode expand(YamlNode node, Map<String, Object> variables,
                                   List<Diagnostic> diagnostics, boolean skipGenerate) {
        if (node instanceof YamlScalar scalar && scalar.value() instanceof String text) {
            Object expanded = interpolate(text, variables, scalar.span(), diagnostics);
            return expanded == text ? node : new YamlScalar(expanded, scalar.span());
        }
        if (node instanceof YamlSeq seq) {
            List<YamlNode> items = new ArrayList<>(seq.items().size());
            for (YamlNode item : seq.items()) {
                items.add(expand(item, variables, diagnostics, skipGenerate));
            }
            return new YamlSeq(List.copyOf(items), seq.span());
        }
        if (node instanceof YamlMap map) {
            List<YamlEntry> entries = new ArrayList<>(map.entries().size());
            for (YamlEntry entry : map.entries()) {
                if (skipGenerate && entry.key().equals("generate")) {
                    entries.add(entry);
                    continue;
                }
                entries.add(new YamlEntry(entry.key(), entry.keySpan(),
                        expand(entry.value(), variables, diagnostics, skipGenerate)));
            }
            return new YamlMap(List.copyOf(entries), map.span());
        }
        return node;
    }

    /** 供 include/extends 路径这类"字符串必须展开成字符串"的场景用。 */
    public static String interpolateText(String text, Map<String, Object> variables,
                                         SourceSpan span, List<Diagnostic> diagnostics) {
        Object value = interpolate(text, variables, span, diagnostics);
        return value instanceof String string ? string : stringify(value);
    }

    private static Object interpolate(String text, Map<String, Object> variables,
                                      SourceSpan span, List<Diagnostic> diagnostics) {
        String escaped = text.replace("$$", "\u0000");
        Matcher matcher = PLACEHOLDER.matcher(escaped);
        if (!matcher.find()) {
            return escaped.equals(text) ? text : escaped.replace("\u0000", "$");
        }
        if (matcher.start() == 0 && matcher.end() == escaped.length()) {
            String name = matcher.group(1) != null ? matcher.group(1) : matcher.group(3);
            String fallback = matcher.group(1) != null ? matcher.group(2) : matcher.group(4);
            Object value = resolve(name, variables);
            if (value != null) {
                return value;
            }
            if (fallback != null) {
                return fallback;
            }
            diagnostics.add(Diagnostic.error("UY113", span,
                            "变量 `" + name + "` 没有定义")
                    .withHint("在 `vars:` 里定义，或用 ${" + name + ":-默认值} 提供默认值"));
            return unresolved(name);
        }
        StringBuilder out = new StringBuilder();
        int last = 0;
        do {
            out.append(escaped, last, matcher.start());
            String name = matcher.group(1) != null ? matcher.group(1) : matcher.group(3);
            String fallback = matcher.group(1) != null ? matcher.group(2) : matcher.group(4);
            Object value = resolve(name, variables);
            if (value != null) {
                out.append(stringify(value));
            } else if (fallback != null) {
                out.append(fallback);
            } else {
                diagnostics.add(Diagnostic.error("UY113", span,
                                "变量 `" + name + "` 没有定义")
                        .withHint("在 `vars:` 里定义，或用 ${" + name + ":-默认值} 提供默认值"));
                out.append(unresolved(name));
            }
            last = matcher.end();
        } while (matcher.find());
        out.append(escaped.substring(last));
        return out.toString().replace("\u0000", "$");
    }

    private static String unresolved(String name) {
        // 用哨兵替换，避免第二遍插值（generate 展开后）重复报同一个变量
        return "\\u0001unresolved:" + name + "\\u0001";
    }

    private static Object resolve(String path, Map<String, Object> variables) {
        if (variables.containsKey(path)) {
            return variables.get(path);
        }
        Object current = variables;
        for (String part : path.split("\\.")) {
            if (current instanceof Map<?, ?> map && map.containsKey(part)) {
                current = map.get(part);
            } else {
                return null;
            }
        }
        return current;
    }

    private static String stringify(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof Double number && number == Math.floor(number)) {
            return String.valueOf(number.longValue());
        }
        return String.valueOf(value);
    }
}
