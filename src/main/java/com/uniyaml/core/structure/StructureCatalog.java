package com.uniyaml.core.structure;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.uniyaml.core.Diagnostic;
import com.uniyaml.core.Docs;
import com.uniyaml.core.Instruction;
import com.uniyaml.core.YamlMap;

/**
 * Turns the {@code structures} / {@code structures_patch} / {@code structures_remove}
 * instructions of a whole compilation into the final set of definitions.
 *
 * <p>Order matters and is fixed here: every definition is read first, then patches are applied
 * in file order, then the removed ids are dropped, and only then are the patterns frozen. That
 * way a patch can replace the layers or add a palette entry, and the "row widths agree" check
 * runs once, on the final shape.
 */
public final class StructureCatalog {

    private StructureCatalog() {
    }

    public static Map<String, StructureDef> build(List<Instruction> instructions,
                                                 List<Diagnostic> diagnostics) {
        Map<String, StructureCollector.Raw> raw = new LinkedHashMap<>();
        List<YamlMap> patches = new ArrayList<>();
        List<String> removals = new ArrayList<>();

        for (Instruction instruction : instructions) {
            switch (instruction.directive()) {
                case "structures" -> {
                    if (instruction.value() instanceof Map<?, ?> map) {
                        for (Object value : map.values()) {
                            if (value instanceof StructureCollector.Raw definition) {
                                raw.putIfAbsent(definition.id(), definition);
                            }
                        }
                    }
                }
                case "structures_patch" -> {
                    if (instruction.value() instanceof List<?> list) {
                        for (Object value : list) {
                            if (value instanceof YamlMap patch) {
                                patches.add(patch);
                            }
                        }
                    }
                }
                case "structures_remove" -> {
                    if (instruction.value() instanceof List<?> list) {
                        for (Object value : list) {
                            if (value instanceof String id) {
                                removals.add(id);
                            }
                        }
                    }
                }
                default -> {
                }
            }
        }

        for (YamlMap patch : patches) {
            StructureCollector.patch(raw, patch, diagnostics);
        }
        for (String id : removals) {
            if (raw.remove(id) == null) {
                diagnostics.add(Diagnostic.warning("UY137", null,
                        Docs.fmt("`structures_remove` 里的 `", "`structures_remove` lists `") + id
                                + Docs.fmt("` 不是已定义的结构", "`, which is not a defined structure")));
            }
        }

        Map<String, StructureDef> definitions = new LinkedHashMap<>();
        for (StructureCollector.Raw definition : raw.values()) {
            // An unpatched definition was already validated while it was collected; compiling it
            // again would only repeat the same diagnostics.
            StructureDef def = definition.patched || definition.compiled == null
                    ? StructureCollector.freeze(definition, diagnostics)
                    : definition.compiled;
            if (def != null) {
                definitions.put(def.id(), def);
            }
        }
        return definitions;
    }

    /** The structure a controller block is responsible for, if any. */
    public static List<StructureDef> byController(Map<String, StructureDef> definitions,
                                                  String blockId) {
        List<StructureDef> found = new ArrayList<>();
        for (StructureDef def : definitions.values()) {
            if (def.controller().equals(blockId)) {
                found.add(def);
            }
        }
        return found;
    }
}
