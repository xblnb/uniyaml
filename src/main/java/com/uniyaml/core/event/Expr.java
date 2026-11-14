package com.uniyaml.core.event;

import java.util.List;

/** 条件表达式 AST。 */
public sealed interface Expr {

    /** 字面量：数字、布尔、字符串。 */
    record Lit(Object value, ExprType type) implements Expr {
    }

    /** 属性引用，例如 {@code player.health}。 */
    record Path(List<String> segments) implements Expr {

        public String dotted() {
            return String.join(".", segments);
        }
    }

    record Unary(char op, Expr operand) implements Expr {
    }

    record Binary(String op, Expr left, Expr right) implements Expr {
    }
}
