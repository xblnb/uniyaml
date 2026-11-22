package com.uniyaml.core;

import java.util.List;

/** YAML sequence node. */
public record YamlSeq(List<YamlNode> items, SourceSpan span) implements YamlNode {
}
