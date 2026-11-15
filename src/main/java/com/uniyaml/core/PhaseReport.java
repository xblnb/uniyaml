package com.uniyaml.core;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * 每个脚本文件的阶段归属，写进 {@code config/uniyaml/phases.json}。
 *
 * <p>manifest 记录的是"产物字节"，阶段记录的是"改了要不要重启"——两件事分开，
 * 免得阶段信息改变 manifest 的跨加载器字节一致性。</p>
 */
public final class PhaseReport {

    private PhaseReport() {
    }

    /** 单个文件的阶段：startup / data / runtime / mixed / empty。 */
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

    /**
     * @param files 相对路径 -> 阶段（相对 scripts 目录，保证跨机器稳定）
     */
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
