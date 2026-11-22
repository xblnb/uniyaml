package com.uniyaml.core;

import java.util.Map;

/** One parsed directive call. */
public record Instruction(String directive, Object value, SourceSpan span) {

    @SuppressWarnings("unchecked")
    public Map<String, Object> fields() {
        return value instanceof Map<?, ?> map ? (Map<String, Object>) map : Map.of();
    }
}
