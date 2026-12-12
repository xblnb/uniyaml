package com.uniyaml.runtime;

import java.util.Map;

import com.uniyaml.core.structure.StructureDef;

/** The multiblock definitions of the last successful script reload. */
public final class StructureRuntime {

    public static final StructureRuntime INSTANCE = new StructureRuntime();

    private volatile Map<String, StructureDef> definitions = Map.of();

    private StructureRuntime() {
    }

    public void set(Map<String, StructureDef> definitions) {
        this.definitions = Map.copyOf(definitions);
    }

    public Map<String, StructureDef> all() {
        return definitions;
    }

    public StructureDef get(String id) {
        return definitions.get(id);
    }

    public int size() {
        return definitions.size();
    }
}
