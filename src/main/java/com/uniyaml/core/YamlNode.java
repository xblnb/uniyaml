package com.uniyaml.core;

/**
 * 带位置的 YAML 节点。
 *
 * <p>不能直接用 SnakeYAML 的 {@code load()}——那条路会丢掉行列信息，
 * 之后任何报错都只能说"这个文件错了"。这里用 {@code compose()} 拿到 Node 树后
 * 自己转一层，保留每个节点（含键）的起止位置。</p>
 */
public sealed interface YamlNode permits YamlScalar, YamlSeq, YamlMap, YamlInclude {

    SourceSpan span();
}
