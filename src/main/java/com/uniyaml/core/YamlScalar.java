package com.uniyaml.core;

/** YAML scalar node. */
public record YamlScalar(Object value, SourceSpan span) implements YamlNode {
}
