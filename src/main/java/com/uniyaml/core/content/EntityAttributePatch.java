package com.uniyaml.core.content;

import java.util.Map;

import com.uniyaml.core.SourceSpan;

/** A patch for an existing entity type's default attributes (max health, speed, ...). */
public record EntityAttributePatch(String id, Map<String, Double> attributes, SourceSpan span) {

    public boolean isEmpty() {
        return attributes.isEmpty();
    }
}
