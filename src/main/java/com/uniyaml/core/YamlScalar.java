package com.uniyaml.core;

/** 标量节点。{@code value} 已按 YAML 的隐式类型解析（int/bool/double/string/null）。 */
public record YamlScalar(Object value, SourceSpan span) implements YamlNode {
}
