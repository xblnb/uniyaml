package com.uniyaml.core;

/**
 * YAML node with source positions.
 *
 * <p>Do not use SnakeYAML {@code load()}: it drops line/column information, so every
 * error could only point at the file. {@code compose()} gives the node tree and we convert
 * it ourselves, keeping start/end positions for every node (keys included).</p>
 */
public sealed interface YamlNode permits YamlScalar, YamlSeq, YamlMap, YamlInclude {

    SourceSpan span();
}
