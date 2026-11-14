package com.uniyaml.core.event;

import java.util.ArrayList;
import java.util.List;

import com.uniyaml.core.Diagnostic;
import com.uniyaml.core.SourceSpan;
import com.uniyaml.core.Suggestions;

/**
 * 条件表达式解析器：手写词法 + 优先级爬升。
 *
 * <p>刻意做得很小——只有比较、布尔、四则、括号、属性引用。它不是编程语言，
 * 目标是「读一眼就知道在说什么」，并且在编译期就能把所有写错的地方指出来。</p>
 */
public final class ExprParser {

    /** 解析失败时抛出，位置是表达式内的字符下标。 */
    public static final class ExprException extends RuntimeException {

        private final int position;

        ExprException(String message, int position) {
            super(message);
            this.position = position;
        }

        public int position() {
            return position;
        }
    }

    private final String source;
    private int index;

    private ExprParser(String source) {
        this.source = source;
    }

    public static Expr parse(String source) {
        ExprParser parser = new ExprParser(source);
        Expr expr = parser.parseOr();
        parser.skipWhitespace();
        if (parser.index < source.length()) {
            throw new ExprException("无法解析的剩余内容: `" + source.substring(parser.index) + "`", parser.index);
        }
        return expr;
    }

    // ---------------------------------------------------------------- 递归下降

    private Expr parseOr() {
        Expr left = parseAnd();
        while (match("||")) {
            left = new Expr.Binary("||", left, parseAnd());
        }
        return left;
    }

    private Expr parseAnd() {
        Expr left = parseEquality();
        while (match("&&")) {
            left = new Expr.Binary("&&", left, parseEquality());
        }
        return left;
    }

    private Expr parseEquality() {
        Expr left = parseComparison();
        while (true) {
            if (match("==")) {
                left = new Expr.Binary("==", left, parseComparison());
            } else if (match("!=")) {
                left = new Expr.Binary("!=", left, parseComparison());
            } else {
                return left;
            }
        }
    }

    private Expr parseComparison() {
        Expr left = parseAdditive();
        while (true) {
            String op = peekOperator("<=", ">=", "<", ">");
            if (op == null) {
                return left;
            }
            index += op.length();
            left = new Expr.Binary(op, left, parseAdditive());
        }
    }

    private Expr parseAdditive() {
        Expr left = parseMultiplicative();
        while (true) {
            String op = peekOperator("+", "-");
            if (op == null) {
                return left;
            }
            index += op.length();
            left = new Expr.Binary(op, left, parseMultiplicative());
        }
    }

    private Expr parseMultiplicative() {
        Expr left = parseUnary();
        while (true) {
            String op = peekOperator("*", "/", "%");
            if (op == null) {
                return left;
            }
            index += op.length();
            left = new Expr.Binary(op, left, parseUnary());
        }
    }

    private Expr parseUnary() {
        skipWhitespace();
        if (index < source.length() && (source.charAt(index) == '!' || source.charAt(index) == '-')) {
            char op = source.charAt(index++);
            return new Expr.Unary(op, parseUnary());
        }
        return parsePrimary();
    }

    private Expr parsePrimary() {
        skipWhitespace();
        if (index >= source.length()) {
            throw new ExprException("表达式不完整", index);
        }

        char c = source.charAt(index);
        if (c == '(') {
            index++;
            Expr inner = parseOr();
            skipWhitespace();
            if (index >= source.length() || source.charAt(index) != ')') {
                throw new ExprException("缺少右括号 `)`", index);
            }
            index++;
            return inner;
        }

        if (c == '"' || c == '\'') {
            return parseString(c);
        }

        if (Character.isDigit(c)) {
            return parseNumber();
        }

        if (isIdentifierStart(c)) {
            return parseIdentifier();
        }

        throw new ExprException("无法识别的字符 `" + c + "`", index);
    }

    private Expr parseString(char quote) {
        int start = ++index;
        while (index < source.length() && source.charAt(index) != quote) {
            index++;
        }
        if (index >= source.length()) {
            throw new ExprException("字符串没有闭合", start - 1);
        }
        String value = source.substring(start, index);
        index++;
        return new Expr.Lit(value, ExprType.STRING);
    }

    private Expr parseNumber() {
        int start = index;
        while (index < source.length()
                && (Character.isDigit(source.charAt(index)) || source.charAt(index) == '.')) {
            index++;
        }
        String text = source.substring(start, index);
        try {
            return new Expr.Lit(Double.parseDouble(text), ExprType.NUMBER);
        } catch (NumberFormatException e) {
            throw new ExprException("不是合法数字: `" + text + "`", start);
        }
    }

    private Expr parseIdentifier() {
        int start = index;
        while (index < source.length() && isIdentifierPart(source.charAt(index))) {
            index++;
        }
        String text = source.substring(start, index);

        if (text.equals("true")) {
            return new Expr.Lit(Boolean.TRUE, ExprType.BOOLEAN);
        }
        if (text.equals("false")) {
            return new Expr.Lit(Boolean.FALSE, ExprType.BOOLEAN);
        }

        List<String> segments = new ArrayList<>(List.of(text.split("\\.")));
        return new Expr.Path(List.copyOf(segments));
    }

    // ---------------------------------------------------------------- 词法辅助

    private static boolean isIdentifierStart(char c) {
        return Character.isLetter(c) || c == '_';
    }

    private static boolean isIdentifierPart(char c) {
        return Character.isLetterOrDigit(c) || c == '_' || c == '.';
    }

    private void skipWhitespace() {
        while (index < source.length() && Character.isWhitespace(source.charAt(index))) {
            index++;
        }
    }

    private boolean match(String token) {
        skipWhitespace();
        if (source.startsWith(token, index)) {
            // `!` 不能消耗 `!=` 的前缀，`<` 不能消耗 `<=` 的前缀
            if (token.equals("!") || token.equals("<") || token.equals(">")) {
                char next = index + 1 < source.length() ? source.charAt(index + 1) : '\0';
                if (next == '=') {
                    return false;
                }
            }
            index += token.length();
            return true;
        }
        return false;
    }

    private String peekOperator(String... candidates) {
        skipWhitespace();
        for (String candidate : candidates) {
            if (source.startsWith(candidate, index)) {
                if ((candidate.equals("<") || candidate.equals(">")) && index + 1 < source.length()
                        && source.charAt(index + 1) == '=') {
                    continue;
                }
                return candidate;
            }
        }
        return null;
    }

    // ---------------------------------------------------------------- 诊断辅助

    /** 把解析异常变成带位置的诊断（位置是表达式内偏移，报错仍指向整个 YAML 标量）。 */
    public static Diagnostic diagnostic(ExprException error, String expression, SourceSpan span) {
        return Diagnostic.error("UY031", span,
                "条件表达式有语法错误: " + error.getMessage())
                .withHint("表达式: " + expression + "\n位置约在: " + " ".repeat(Math.max(0, error.position())) + "^");
    }

    /** 给"未知属性"这类错误生成建议。 */
    public static String suggest(String path, java.util.Collection<String> candidates) {
        return Suggestions.closest(path, candidates).map(name -> "你是不是想写 `" + name + "`？").orElse("");
    }
}
