package com.uniyaml.core;

import java.util.List;
import java.util.Optional;

/** 映射节点。条目保序，且每条都带键自己的 span（用于"未知字段"定位）。 */
public record YamlMap(List<YamlEntry> entries, SourceSpan span) implements YamlNode {

    public Optional<YamlEntry> entry(String key) {
        return entries.stream().filter(entry -> entry.key().equals(key)).findFirst();
    }

    public boolean isEmpty() {
        return entries.isEmpty();
    }
}
