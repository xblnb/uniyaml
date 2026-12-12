package com.uniyaml.core.function;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.uniyaml.core.Diagnostic;
import com.uniyaml.core.Docs;
import com.uniyaml.core.SourceSpan;

/**
 * Evaluates {@code ${name(arg, ...)}} calls at compile time.
 *
 * <p>Two entry points, matching the two places a call can appear:
 * <ul>
 *   <li>{@link #evaluateWhole} - the scalar is exactly one call, so the typed result is returned
 *       (a list for the shape generators, a number for {@code len});</li>
 *   <li>{@link #substituteInline} - the call sits inside a longer string and is replaced by its
 *       text form.</li>
 * </ul>
 *
 * <p>Arguments must be statically known: a literal, a {@code vars:} entry, or another call. A
 * runtime template ({@code ${player.name}}) is a compile error here - that value only exists in
 * game, and this evaluator runs while the user types.
 */
public final class CallEvaluator {

    private static final int MAX_DEPTH = 3;
    private static final Object UNRESOLVED = new Object();

    private CallEvaluator() {
    }

    /** The typed result when {@code text} is exactly one call, otherwise {@code null}. */
    public static Object evaluateWhole(String text, Map<String, Object> variables,
                                       SourceSpan span, List<Diagnostic> diagnostics) {
        String trimmed = text.trim();
        if (!trimmed.startsWith("${") || !trimmed.endsWith("}")) {
            return null;
        }
        int end = matchingBrace(trimmed, 1);
        if (end != trimmed.length() - 1) {
            return null;
        }
        String inner = trimmed.substring(2, end).trim();
        if (!looksLikeCall(inner)) {
            return null;
        }
        Object value = eval(inner, variables, span, diagnostics, 0);
        return value == UNRESOLVED ? null : value;
    }

    /** Replaces every call inside {@code text} with its text form; variables are left alone. */
    public static String substituteInline(String text, Map<String, Object> variables,
                                          SourceSpan span, List<Diagnostic> diagnostics) {
        if (text.indexOf("${") < 0) {
            return text;
        }
        StringBuilder out = new StringBuilder();
        int index = 0;
        while (index < text.length()) {
            int start = text.indexOf("${", index);
            if (start < 0) {
                out.append(text, index, text.length());
                break;
            }
            if (start > 0 && text.charAt(start - 1) == '$') {
                // $${...} is the documented escape for a literal ${...}
                out.append(text, index, start + 2);
                index = start + 2;
                continue;
            }
            int end = matchingBrace(text, start + 1);
            if (end < 0) {
                out.append(text, index, text.length());
                break;
            }
            String inner = text.substring(start + 2, end).trim();
            out.append(text, index, start);
            if (!looksLikeCall(inner)) {
                out.append(text, start, end + 1);
            } else {
                Object value = eval(inner, variables, span, diagnostics, 0);
                if (value == UNRESOLVED) {
                    out.append(text, start, end + 1);
                } else if (value instanceof List<?>) {
                    diagnostics.add(Diagnostic.error("UY142", span,
                                    Docs.fmt("函数 `", "Function `") + callName(inner)
                                            + Docs.fmt("` 返回列表，只能单独占一个值，不能拼进字符串",
                                            "` returns a list; it must be the whole value, not part of a string"))
                            .withHint(Docs.fmt("把整个字段写成 ${", "Write the whole field as ${")
                                    + callName(inner) + "(...)}"));
                    out.append(text, start, end + 1);
                } else {
                    out.append(stringify(value));
                }
            }
            index = end + 1;
        }
        return out.toString();
    }

    // ---------------------------------------------------------------- parsing

    private static Object eval(String inner, Map<String, Object> variables, SourceSpan span,
                               List<Diagnostic> diagnostics, int depth) {
        if (depth > MAX_DEPTH) {
            diagnostics.add(Diagnostic.error("UY144", span,
                    Docs.fmt("函数嵌套超过 " + MAX_DEPTH + " 层", "Function nesting deeper than " + MAX_DEPTH)));
            return UNRESOLVED;
        }
        int open = inner.indexOf('(');
        if (open <= 0 || !inner.endsWith(")")) {
            return UNRESOLVED;
        }
        String name = inner.substring(0, open).trim();
        String argText = inner.substring(open + 1, inner.length() - 1);
        List<String> rawArgs = splitArgs(argText);

        List<Object> args = new ArrayList<>(rawArgs.size());
        for (String raw : rawArgs) {
            Object value = parseArg(raw, variables, span, diagnostics, depth);
            if (value == UNRESOLVED) {
                return UNRESOLVED;
            }
            args.add(value);
        }

        Optional<FunctionSpec> found = FunctionRegistry.INSTANCE.get(name);
        if (found.isEmpty()) {
            String hint = FunctionRegistry.INSTANCE.closest(name)
                    .map(guess -> Docs.fmt("你是不是想写 `", "Did you mean `") + guess
                            + Docs.fmt("`？\n", "`?\n"))
                    .orElse("");
            diagnostics.add(Diagnostic.error("UY140", span,
                            Docs.fmt("未知函数 `", "Unknown function `") + name + "`")
                    .withHint(hint + Docs.fmt("可用函数: ", "Available: ")
                            + String.join(", ", FunctionRegistry.INSTANCE.ids())));
            return UNRESOLVED;
        }
        FunctionSpec spec = found.get();

        if (args.size() < spec.requiredCount() || args.size() > spec.params().size()) {
            diagnostics.add(Diagnostic.error("UY141", span,
                            Docs.fmt("函数 `", "Function `") + name + Docs.fmt("` 参数个数不对：需要 ",
                                    "` takes ") + spec.requiredCount() + ".." + spec.params().size()
                                    + Docs.fmt(" 个，给了 ", " argument(s), got ") + args.size())
                    .withHint(spec.signature()));
            return UNRESOLVED;
        }

        List<Object> resolved = new ArrayList<>(spec.params().size());
        for (int i = 0; i < spec.params().size(); i++) {
            ParamSpec param = spec.params().get(i);
            Object value = i < args.size() ? args.get(i) : param.fallback();
            if (value == null) {
                diagnostics.add(Diagnostic.error("UY141", span,
                        Docs.fmt("函数 `", "Function `") + name + Docs.fmt("` 缺少参数 `", "` is missing `")
                                + param.name() + "`").withHint(spec.signature()));
                return UNRESOLVED;
            }
            if (!param.type().accepts(value)) {
                diagnostics.add(Diagnostic.error("UY141", span,
                                Docs.fmt("函数 `", "Function `") + name + Docs.fmt("` 的参数 `", "` parameter `")
                                        + param.name() + Docs.fmt("` 需要", "` needs ")
                                        + param.type().label() + Docs.fmt("，实际是 ",
                                        "; got ") + describe(value))
                        .withHint(spec.signature()));
                return UNRESOLVED;
            }
            if (param.type() == ValueType.INT) {
                int number = (Integer) value;
                if (number < param.min() || number > param.max()) {
                    diagnostics.add(Diagnostic.error("UY141", span,
                            Docs.fmt("函数 `", "Function `") + name + Docs.fmt("` 的参数 `", "` parameter `")
                                    + param.name() + Docs.fmt("` 超出范围 ", "` is out of range ")
                                    + param.min() + ".." + param.max() + "：" + number));
                    return UNRESOLVED;
                }
            }
            resolved.add(value);
        }

        try {
            Object result = spec.impl().apply(resolved);
            if (!spec.returns().accepts(result)) {
                diagnostics.add(Diagnostic.error("UY141", span,
                        Docs.fmt("函数 `", "Function `") + name + Docs.fmt("` 的返回值类型不对（内部错误）",
                                "` returned the wrong type (internal error)")));
                return UNRESOLVED;
            }
            return result;
        } catch (IllegalArgumentException e) {
            diagnostics.add(Diagnostic.error("UY141", span,
                    Docs.fmt("函数 `", "Function `") + name + Docs.fmt("` 求值失败: ", "` failed: ")
                            + e.getMessage()).withHint(spec.signature()));
            return UNRESOLVED;
        }
    }

    private static Object parseArg(String raw, Map<String, Object> variables, SourceSpan span,
                                   List<Diagnostic> diagnostics, int depth) {
        String text = raw.trim();
        if (text.isEmpty()) {
            return UNRESOLVED;
        }
        if (text.length() >= 2 && (text.charAt(0) == '"' || text.charAt(0) == '\'')) {
            char quote = text.charAt(0);
            int close = text.lastIndexOf(quote);
            if (close <= 0 || close != text.length() - 1) {
                diagnostics.add(Diagnostic.error("UY141", span,
                        Docs.fmt("字符串参数没有闭合的引号: ", "Unterminated string argument: ") + text));
                return UNRESOLVED;
            }
            return text.substring(1, close);
        }
        if (text.matches("-?\\d+")) {
            try {
                return Integer.parseInt(text);
            } catch (NumberFormatException e) {
                diagnostics.add(Diagnostic.error("UY141", span,
                        Docs.fmt("整数超出范围: ", "Integer out of range: ") + text));
                return UNRESOLVED;
            }
        }
        if (text.equals("true") || text.equals("false")) {
            return Boolean.parseBoolean(text);
        }
        if (text.startsWith("[") && text.endsWith("]")) {
            List<Object> values = new ArrayList<>();
            for (String part : splitArgs(text.substring(1, text.length() - 1))) {
                Object value = parseArg(part, variables, span, diagnostics, depth + 1);
                if (value == UNRESOLVED) {
                    return UNRESOLVED;
                }
                values.add(value);
            }
            return values;
        }
        if (looksLikeCall(text)) {
            return eval(text, variables, span, diagnostics, depth + 1);
        }
        if (text.matches("[A-Za-z_][A-Za-z0-9_.-]*")) {
            Object value = variables.get(text);
            if (value != null) {
                return value;
            }
            if (isRuntimeTemplate(text)) {
                diagnostics.add(Diagnostic.error("UY142", span,
                                Docs.fmt("`", "`") + text
                                        + Docs.fmt("` 是运行期变量，函数参数必须是编译期能算出来的值",
                                        "` is a runtime value; function arguments must be known at compile time"))
                        .withHint(Docs.fmt("运行期逻辑放在 `on:` 条件里", "Runtime logic belongs in `on:` conditions")));
            } else {
                diagnostics.add(Diagnostic.error("UY113", span,
                                Docs.fmt("变量 `", "Variable `") + text + Docs.fmt("` 没有定义", "` is not defined"))
                        .withHint(Docs.fmt("在 `vars:` 里定义它，或直接写字面量",
                                "Define it under `vars:` or pass a literal")));
            }
            return UNRESOLVED;
        }
        diagnostics.add(Diagnostic.error("UY141", span,
                Docs.fmt("无法解析的参数: ", "Cannot parse the argument: ") + text));
        return UNRESOLVED;
    }

    private static boolean isRuntimeTemplate(String name) {
        return name.startsWith("vars.") || name.startsWith("pvar.") || name.startsWith("player.")
                || name.startsWith("event.") || name.startsWith("level.") || name.startsWith("block.")
                || name.startsWith("entity.") || name.startsWith("item.") || name.equals("message");
    }

    /** Splits arguments on top-level commas, respecting quotes and nested parentheses. */
    private static List<String> splitArgs(String text) {
        List<String> parts = new ArrayList<>();
        int depth = 0;
        char quote = 0;
        int start = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quote != 0) {
                if (c == quote) {
                    quote = 0;
                }
                continue;
            }
            if (c == '"' || c == '\'') {
                quote = c;
            } else if (c == '(' || c == '[') {
                depth++;
            } else if (c == ')' || c == ']') {
                depth--;
            } else if (c == ',' && depth == 0) {
                parts.add(text.substring(start, i));
                start = i + 1;
            }
        }
        String tail = text.substring(start);
        if (!tail.isBlank() || !parts.isEmpty()) {
            parts.add(tail);
        }
        return parts;
    }

    /** Index of the brace that closes the one at {@code open}, or -1. Skips quoted braces. */
    private static int matchingBrace(String text, int open) {
        int depth = 0;
        char quote = 0;
        for (int i = open; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quote != 0) {
                if (c == quote) {
                    quote = 0;
                }
                continue;
            }
            if (c == '"' || c == '\'') {
                quote = c;
            } else if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth--;
                if (depth == 0) {
                    return i;
                }
            }
        }
        return -1;
    }

    private static boolean looksLikeCall(String inner) {
        int open = inner.indexOf('(');
        return open > 0 && inner.endsWith(")")
                && inner.substring(0, open).trim().matches("[a-z_][a-z0-9_]*");
    }

    private static String callName(String inner) {
        int open = inner.indexOf('(');
        return open > 0 ? inner.substring(0, open).trim() : inner;
    }

    private static String stringify(Object value) {
        return String.valueOf(value);
    }

    private static String describe(Object value) {
        if (value instanceof String) {
            return "string";
        }
        if (value instanceof Integer || value instanceof Long) {
            return "int";
        }
        if (value instanceof Boolean) {
            return "bool";
        }
        if (value instanceof List<?>) {
            return "list";
        }
        return value == null ? "null" : value.getClass().getSimpleName();
    }
}
