package com.uniyaml.core;

import java.util.List;
import java.util.Map;

/**
 * JSON 树的语义比较：对象键顺序无关，数字按数值比较。
 *
 * <p>一致性用例不能按字节比较——不同实现的对象键顺序、空白都可能不同，
 * 规范只约束语义。</p>
 */
public final class JsonEquality {

    private JsonEquality() {
    }

    public static boolean equal(Object left, Object right) {
        if (left == null || right == null) {
            return left == right;
        }
        if (left instanceof Number a && right instanceof Number b) {
            return a.doubleValue() == b.doubleValue();
        }
        if (left instanceof Map<?, ?> a && right instanceof Map<?, ?> b) {
            if (!a.keySet().equals(b.keySet())) {
                return false;
            }
            for (Object key : a.keySet()) {
                if (!equal(a.get(key), b.get(key))) {
                    return false;
                }
            }
            return true;
        }
        if (left instanceof List<?> a && right instanceof List<?> b) {
            if (a.size() != b.size()) {
                return false;
            }
            for (int i = 0; i < a.size(); i++) {
                if (!equal(a.get(i), b.get(i))) {
                    return false;
                }
            }
            return true;
        }
        return left.equals(right);
    }
}
