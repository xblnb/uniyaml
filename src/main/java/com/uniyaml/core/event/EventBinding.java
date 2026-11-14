package com.uniyaml.core.event;

import java.util.List;
import java.util.Map;

import com.uniyaml.core.SourceSpan;

/**
 * 编译好的一条事件绑定：事件 + 条件 + 动作。
 *
 * <p>条件保留源码文本，运行期报错时能直接说出"是哪一条条件"，而不是只给一个 AST。</p>
 */
public record EventBinding(String eventId, List<Condition> conditions, List<ActionCall> actions,
                           SourceSpan span) {

    /** 一条条件：解析后的表达式 + 原始文本。 */
    public record Condition(Expr expr, String source) {
    }

    /** 一次动作调用：动作 id + 已校验的字段值。 */
    public record ActionCall(String id, Map<String, Object> fields, SourceSpan span) {
    }
}
