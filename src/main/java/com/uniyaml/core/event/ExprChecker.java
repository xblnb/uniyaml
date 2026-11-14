package com.uniyaml.core.event;

import java.util.List;
import java.util.Map;

import com.uniyaml.core.Diagnostic;
import com.uniyaml.core.SourceSpan;
import com.uniyaml.core.Suggestions;

/**
 * 表达式的编译期类型检查。
 *
 * <p>目标不是完备的类型系统，而是把三类错误在写的时候指出来：
 * 属性名写错、类型对不上、条件不是布尔值。</p>
 */
public final class ExprChecker {

    private ExprChecker() {
    }

    /** 推断类型；遇到错误时返回 null 并写入 diagnostics。 */
    public static ExprType infer(Expr expr, Map<String, PropertySpec> properties,
                                 List<Diagnostic> diagnostics, SourceSpan span) {
        return switch (expr) {
            case Expr.Lit literal -> literal.type();
            case Expr.Path path -> resolvePath(path, properties, diagnostics, span);
            case Expr.Unary unary -> checkUnary(unary, properties, diagnostics, span);
            case Expr.Binary binary -> checkBinary(binary, properties, diagnostics, span);
        };
    }

    private static ExprType resolvePath(Expr.Path path, Map<String, PropertySpec> properties,
                                       List<Diagnostic> diagnostics, SourceSpan span) {
        PropertySpec spec = properties.get(path.dotted());
        if (spec != null) {
            return spec.type();
        }

        // 持久变量：vars.<name>，未声明也允许（缺省为 0），类型固定 NUMBER
        if (path.dotted().startsWith("vars.") && path.dotted().length() > "vars.".length()) {
            String name = path.dotted().substring("vars.".length());
            if (!name.matches("[a-z0-9_]+")) {
                diagnostics.add(Diagnostic.error("UY032", span,
                        "变量名 `" + name + "` 不合法")
                        .withHint("变量名只能用小写字母、数字、下划线，例如 vars.heals"));
                return null;
            }
            return ExprType.NUMBER;
        }

        // 玩家级变量：pvar.<name>，语义同上
        if (path.dotted().startsWith("pvar.") && path.dotted().length() > "pvar.".length()) {
            String name = path.dotted().substring("pvar.".length());
            if (!name.matches("[a-z0-9_]+")) {
                diagnostics.add(Diagnostic.error("UY032", span,
                        "玩家变量名 `" + name + "` 不合法")
                        .withHint("变量名只能用小写字母、数字、下划线，例如 pvar.checkin"));
                return null;
            }
            return ExprType.NUMBER;
        }

        String suggestion = Suggestions.closest(path.dotted(), properties.keySet())
                .map(name -> "你是不是想写 `" + name + "`？\n")
                .orElse("");
        diagnostics.add(Diagnostic.error("UY032", span,
                        "事件没有属性 `" + path.dotted() + "`")
                .withHint(suggestion + "可用属性: " + String.join(", ", properties.keySet())
                        + "；变量用 vars.<name>"));
        return null;
    }

    private static ExprType checkUnary(Expr.Unary unary, Map<String, PropertySpec> properties,
                                       List<Diagnostic> diagnostics, SourceSpan span) {
        ExprType operand = infer(unary.operand(), properties, diagnostics, span);
        if (operand == null) {
            return null;
        }
        if (unary.op() == '!') {
            if (operand != ExprType.BOOLEAN) {
                diagnostics.add(Diagnostic.error("UY033", span,
                        "`!` 需要布尔值，实际是" + operand.label()));
                return null;
            }
            return ExprType.BOOLEAN;
        }
        if (operand != ExprType.NUMBER) {
            diagnostics.add(Diagnostic.error("UY033", span,
                    "`-` 需要数字，实际是" + operand.label()));
            return null;
        }
        return ExprType.NUMBER;
    }

    private static ExprType checkBinary(Expr.Binary binary, Map<String, PropertySpec> properties,
                                        List<Diagnostic> diagnostics, SourceSpan span) {
        ExprType left = infer(binary.left(), properties, diagnostics, span);
        ExprType right = infer(binary.right(), properties, diagnostics, span);
        if (left == null || right == null) {
            return null;
        }

        String op = binary.op();
        if (op.equals("&&") || op.equals("||")) {
            if (left != ExprType.BOOLEAN || right != ExprType.BOOLEAN) {
                diagnostics.add(Diagnostic.error("UY033", span,
                        "`" + op + "` 需要两个布尔值，实际是" + left.label() + " 和 " + right.label()));
                return null;
            }
            return ExprType.BOOLEAN;
        }

        if (op.equals("<") || op.equals("<=") || op.equals(">") || op.equals(">=")) {
            if (left != right || (left != ExprType.NUMBER && left != ExprType.STRING)) {
                diagnostics.add(Diagnostic.error("UY033", span,
                        "`" + op + "` 两侧必须是同类型的数字或字符串，实际是"
                                + left.label() + " 和 " + right.label()));
                return null;
            }
            return ExprType.BOOLEAN;
        }

        if (op.equals("==") || op.equals("!=")) {
            if (left != right) {
                diagnostics.add(Diagnostic.error("UY033", span,
                        "`" + op + "` 两侧类型不同: " + left.label() + " 和 " + right.label()));
                return null;
            }
            return ExprType.BOOLEAN;
        }

        // 四则运算
        if (left != ExprType.NUMBER || right != ExprType.NUMBER) {
            diagnostics.add(Diagnostic.error("UY033", span,
                    "`" + op + "` 需要两个数字，实际是" + left.label() + " 和 " + right.label()));
            return null;
        }
        return ExprType.NUMBER;
    }
}
