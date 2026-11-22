package com.uniyaml.core;

/** An `!include` node. */
public record YamlInclude(String target, SourceSpan span) implements YamlNode {
}
