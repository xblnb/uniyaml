package com.uniyaml.core;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Which phase each generated file belongs to. */
public final class PhaseReport {

    private PhaseReport() {
    }

    public static String classify(CompiledScript script) {
        List<Phase> phases = new ArrayList<>();
        for (Instruction instruction : script.instructions()) {
            Phase phase = Phase.of(instruction.directive());
            if (!phases.contains(phase)) {
                phases.add(phase);
            }
        }
        if (phases.isEmpty()) {
            return "empty";
        }
        if (phases.contains(Phase.STARTUP) && phases.size() > 1) {
            return "mixed";
        }
        return phases.get(0).name().toLowerCase(java.util.Locale.ROOT);
    }

    public static String of(Map<String, String> files) {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("schema", "uniyaml/phases@1");

        Map<String, String> sorted = new TreeMap<>(files);
        root.put("files", sorted);

        Map<String, Integer> counts = new TreeMap<>();
        for (String phase : sorted.values()) {
            counts.merge(phase, 1, Integer::sum);
        }
        root.put("counts", counts);

        List<String> mixed = new ArrayList<>();
        sorted.forEach((path, phase) -> {
            if ("mixed".equals(phase)) {
                mixed.add(path);
            }
        });
        root.put("mixed", mixed);
        return JsonCanonical.write(root) + "\n";
    }
}
