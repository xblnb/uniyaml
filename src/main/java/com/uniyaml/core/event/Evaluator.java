package com.uniyaml.core.event;

import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * 条件求值器。
 *
 * <p>值域只有 Double / Boolean / String，足够表达"血量小于 10 且玩家有权限"这类判断，
 * 也避免了在 YAML 里引入一套对象模型。</p>
 */
public final class Evaluator {

    private Evaluator() {
    }

    /** @param resolver 把 {@code player.health} 解析成实际值；缺失返回 null */
    public static Object eval(Expr expr, Function<String, Object> resolver) {
        return switch (expr) {
            case Expr.Lit literal -> literal.value();
            case Expr.Path path -> resolver.apply(path.dotted());
            case Expr.Unary unary -> switch (unary.op()) {
                case '!' -> !truthy(eval(unary.operand(), resolver));
                case '-' -> -number(eval(unary.operand(), resolver));
                default -> throw new IllegalStateException("未知一元运算符 " + unary.op());
            };
            case Expr.Binary binary -> evalBinary(binary, resolver);
        };
    }

    private static Object evalBinary(Expr.Binary binary, Function<String, Object> resolver) {
        String op = binary.op();

        if (op.equals("&&")) {
            Object left = eval(binary.left(), resolver);
            return truthy(left) && truthy(eval(binary.right(), resolver));
        }
        if (op.equals("||")) {
            Object left = eval(binary.left(), resolver);
            return truthy(left) || truthy(eval(binary.right(), resolver));
        }

        Object left = eval(binary.left(), resolver);
        Object right = eval(binary.right(), resolver);

        if (op.equals("==")) {
            return equalValues(left, right);
        }
        if (op.equals("!=")) {
            return !equalValues(left, right);
        }

        if (left instanceof String || right instanceof String) {
            int comparison = String.valueOf(left).compareTo(String.valueOf(right));
            return compare(op, comparison);
        }

        double a = number(left);
        double b = number(right);
        int comparison = Double.compare(a, b);

        return switch (op) {
            case "<" -> a < b;
            case "<=" -> a <= b;
            case ">" -> a > b;
            case ">=" -> a >= b;
            case "+" -> a + b;
            case "-" -> a - b;
            case "*" -> a * b;
            case "/" -> b == 0 ? Double.NaN : a / b;
            case "%" -> b == 0 ? Double.NaN : a % b;
            default -> throw new IllegalStateException("未知运算符 " + op);
        };
    }

    private static boolean compare(String op, int comparison) {
        return switch (op) {
            case "<" -> comparison < 0;
            case "<=" -> comparison <= 0;
            case ">" -> comparison > 0;
            case ">=" -> comparison >= 0;
            default -> false;
        };
    }

    private static boolean equalValues(Object left, Object right) {
        if (left instanceof Number a && right instanceof Number b) {
            return a.doubleValue() == b.doubleValue();
        }
        return java.util.Objects.equals(left, right);
    }

    public static boolean truthy(Object value) {
        return value instanceof Boolean bool && bool;
    }

    private static double number(Object value) {
        return value instanceof Number number ? number.doubleValue() : 0.0;
    }

    /** 便于调试与 dry-run 输出。 */
    public static String describe(Object value) {
        if (value == null) {
            return "null";
        }
        if (value instanceof Double number && number == Math.floor(number)) {
            return String.valueOf(number.longValue());
        }
        return String.valueOf(value);
    }

    /** 所有条件都成立才返回 true（AND 语义）。 */
    public static boolean allConditions(List<EventBinding.Condition> conditions, Map<String, Object> values) {
        for (EventBinding.Condition condition : conditions) {
            if (!truthy(eval(condition.expr(), values::get))) {
                return false;
            }
        }
        return true;
    }
}
