package com.uniyaml.core.worldgen;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import com.uniyaml.core.SourceSpan;

/** One generated worldgen feature. */
public record WorldgenFeature(String id, Map<String, String> files, SourceSpan span) {

    public WorldgenFeature {
        files = Collections.unmodifiableMap(new LinkedHashMap<>(files));
    }
}
