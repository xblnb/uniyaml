package com.uniyaml.core;

/** A key/value entry in a YAML map. */
public record YamlEntry(String key, SourceSpan keySpan, YamlNode value) {
}
