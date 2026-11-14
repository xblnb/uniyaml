package com.uniyaml.core;

import java.util.List;

/** 序列节点。 */
public record YamlSeq(List<YamlNode> items, SourceSpan span) implements YamlNode {
}
