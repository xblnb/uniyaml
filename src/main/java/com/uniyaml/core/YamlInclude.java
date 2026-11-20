package com.uniyaml.core;

/** 未展开的 {@code !include 路径} 节点；由 ScriptResolver 递归解析。 */
public record YamlInclude(String target, SourceSpan span) implements YamlNode {
}
