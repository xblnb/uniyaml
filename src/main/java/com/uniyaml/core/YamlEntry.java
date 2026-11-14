package com.uniyaml.core;

/** 映射中的一条：键名、键的位置、值节点。 */
public record YamlEntry(String key, SourceSpan keySpan, YamlNode value) {
}
