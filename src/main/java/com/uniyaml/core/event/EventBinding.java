package com.uniyaml.core.event;

import java.util.List;
import java.util.Map;

import com.uniyaml.core.SourceSpan;

/** One parsed event binding. */
public record EventBinding(String eventId, List<Condition> conditions, List<ActionCall> actions,
                           SourceSpan span) {

/** One parsed event binding. */
    public record Condition(Expr expr, String source) {
    }

/** One parsed event binding. */
    public record ActionCall(String id, Map<String, Object> fields, SourceSpan span) {
    }
}
