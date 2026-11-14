package com.uniyaml.core;

import java.util.Map;

/**
 * 编译产物：一条已通过校验的指令。
 *
 * @param directive 指令 id
 * @param value     已转成普通 Java 对象的值（字符串/列表/映射）
 * @param span      指令在源码中的位置，运行期异常靠它回溯
 */
public record Instruction(String directive, Object value, SourceSpan span) {

    @SuppressWarnings("unchecked")
    public Map<String, Object> fields() {
        return value instanceof Map<?, ?> map ? (Map<String, Object>) map : Map.of();
    }
}
