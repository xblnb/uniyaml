package com.uniyaml.core;

import java.util.List;
import java.util.Optional;

/** YAML mapping node with spans. */
public record YamlMap(List<YamlEntry> entries, SourceSpan span) implements YamlNode {

    public Optional<YamlEntry> entry(String key) {
        return entries.stream().filter(entry -> entry.key().equals(key)).findFirst();
    }

    public boolean isEmpty() {
        return entries.isEmpty();
    }
}
