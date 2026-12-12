package com.uniyaml.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Expands `${...}` variables, skipping runtime templates. */
public final class VariableExpander {

    private static final Pattern PLACEHOLDER = Pattern.compile(
            "\\$\\{([A-Za-z_][A-Za-z0-9_.-]*)(?::-([^}]*))?\\}"
                    + "|\\{\\{\\s*([A-Za-z_][A-Za-z0-9_.-]*)"
                    + "(?:\\s*\\|\\s*default\\(\\s*[\"']?([^\"')]*)[\"']?\\s*\\))?\\s*\\}\\}");

    private VariableExpander() {
    }

    public static YamlNode expand(YamlNode node, Map<String, Object> variables,
                                  List<Diagnostic> diagnostics) {
        return expand(node, variables, diagnostics, false, false);
    }

    public static YamlNode expandSkippingGenerate(YamlNode node, Map<String, Object> variables,
                                                  List<Diagnostic> diagnostics) {
        return expand(node, variables, diagnostics, true, false);
    }

    /**
     * Document-level interpolation: skips {@code generate:} (local loop variables) and {@code on:} (runtime templates).
     *
     * <p>Inside {@code on:}, {@code ${player.name}} / {@code ${vars.x}} belong to the event layer
     * ({@link com.uniyaml.core.event.Templates}) and render in game; treating them as file
     * variables here would mark them undefined and disable the whole script.</p>
     */
    public static YamlNode expandSkippingRuntimeTemplates(YamlNode node, Map<String, Object> variables,
                                                          List<Diagnostic> diagnostics) {
        return expand(node, variables, diagnostics, true, true);
    }

    private static YamlNode expand(YamlNode node, Map<String, Object> variables,
                                   List<Diagnostic> diagnostics, boolean skipGenerate,
                                   boolean skipRuntimeTemplates) {
        if (node instanceof YamlScalar scalar && scalar.value() instanceof String text) {
            Object expanded = interpolate(text, variables, scalar.span(), diagnostics);
            return expanded == text ? node : new YamlScalar(expanded, scalar.span());
        }
        if (node instanceof YamlSeq seq) {
            List<YamlNode> items = new ArrayList<>(seq.items().size());
            for (YamlNode item : seq.items()) {
                items.add(expand(item, variables, diagnostics, skipGenerate, skipRuntimeTemplates));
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
                if (skipRuntimeTemplates && entry.key().equals("on")) {
                    entries.add(entry);
                    continue;
                }
                entries.add(new YamlEntry(entry.key(), entry.keySpan(),
                        expand(entry.value(), variables, diagnostics, skipGenerate, skipRuntimeTemplates)));
            }
            return new YamlMap(List.copyOf(entries), map.span());
        }
        return node;
    }

    public static String interpolateText(String text, Map<String, Object> variables,
                                         SourceSpan span, List<Diagnostic> diagnostics) {
        Object value = interpolate(text, variables, span, diagnostics);
        return value instanceof String string ? string : stringify(value);
    }

    private static Object interpolate(String text, Map<String, Object> variables,
                                      SourceSpan span, List<Diagnostic> diagnostics) {
        // Compile-time function calls first: ${name(args)}. A call that is the whole value keeps
        // its type (a list for the shape generators, an int for len), otherwise it is inlined.
        Object call = com.uniyaml.core.function.CallEvaluator.evaluateWhole(
                text, variables, span, diagnostics);
        if (call != null) {
            return call;
        }
        text = com.uniyaml.core.function.CallEvaluator.substituteInline(
                text, variables, span, diagnostics);

        String escaped = text.replace("$$", "\u0000");
        Matcher matcher = PLACEHOLDER.matcher(escaped);
        if (!matcher.find()) {
            return escaped.equals(text) ? text : escaped.replace("\u0000", "$");
        }
        if (matcher.start() == 0 && matcher.end() == escaped.length()) {
            String name = matcher.group(1) != null ? matcher.group(1) : matcher.group(3);
            String fallback = matcher.group(1) != null ? matcher.group(2) : matcher.group(4);
            if (isRuntimeTemplate(name)) {
                return text;
            }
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
            if (isRuntimeTemplate(name)) {
                out.append(matcher.group());
                last = matcher.end();
                continue;
            }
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
        // Replace with a sentinel so the second pass (after generate) does not report it again.
        return "\\u0001unresolved:" + name + "\\u0001";
    }

    /**
     * Runtime templates: {@code vars.<name>} / {@code pvar.<name>} are rendered from saved data,
     * so they are neither interpolated nor reported as undefined at compile time.
     *
     * <p>Same rule as {@code ExprChecker}: undeclared {@code vars.x} is allowed and defaults to 0.
     * </p>
     */
    private static boolean isRuntimeTemplate(String name) {
        return name.startsWith("vars.") && name.length() > "vars.".length()
                || name.startsWith("pvar.") && name.length() > "pvar.".length();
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
