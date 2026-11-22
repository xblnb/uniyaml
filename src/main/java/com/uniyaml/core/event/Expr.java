package com.uniyaml.core.event;

import java.util.List;

public sealed interface Expr {

/** Condition expression tree. */
    record Lit(Object value, ExprType type) implements Expr {
    }

/** Condition expression tree. */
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
