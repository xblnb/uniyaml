package com.uniyaml.core.topology;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import com.uniyaml.core.Diagnostic;
import com.uniyaml.core.YamlEntry;
import com.uniyaml.core.YamlMap;
import com.uniyaml.core.YamlNode;
import com.uniyaml.core.YamlScalar;
import com.uniyaml.core.YamlSeq;

/** 解析 {@code topology:} 指令（例外配置）。 */
public final class TopologyParser {

    private TopologyParser() {
    }

    public static TopologyConfig parse(YamlMap node, List<Diagnostic> diagnostics) {
        List<List<String>> allowedCycles = new ArrayList<>();
        Set<String> allowedOrphans = new LinkedHashSet<>();
        boolean disabled = false;
        boolean ok = true;

        for (YamlEntry entry : node.entries()) {
            switch (entry.key()) {
                case "disabled" -> disabled = readBool(entry, diagnostics);
                case "allowed_orphans" -> {
                    if (entry.value() instanceof YamlSeq seq) {
                        for (YamlNode item : seq.items()) {
                            if (item instanceof YamlScalar scalar && scalar.value() instanceof String text) {
                                allowedOrphans.add(text);
                            } else {
                                ok = false;
                                diagnostics.add(Diagnostic.error("UY004", item.span(),
                                        "`topology.allowed_orphans` 里每一项都应是物品 id 字符串"));
                            }
                        }
                    } else {
                        ok = false;
                        diagnostics.add(Diagnostic.error("UY004", entry.value().span(),
                                "`topology.allowed_orphans` 期望列表"));
                    }
                }
                case "allowed_cycles" -> {
                    if (entry.value() instanceof YamlSeq seq) {
                        for (YamlNode item : seq.items()) {
                            if (item instanceof YamlSeq cycle) {
                                List<String> ids = new ArrayList<>();
                                for (YamlNode node2 : cycle.items()) {
                                    if (node2 instanceof YamlScalar scalar
                                            && scalar.value() instanceof String text) {
                                        ids.add(text);
                                    }
                                }
                                if (ids.size() > 1) {
                                    allowedCycles.add(List.copyOf(ids));
                                }
                            } else {
                                ok = false;
                                diagnostics.add(Diagnostic.error("UY004", item.span(),
                                        "`topology.allowed_cycles` 的每一项应是一个物品 id 列表"));
                            }
                        }
                    } else {
                        ok = false;
                        diagnostics.add(Diagnostic.error("UY004", entry.value().span(),
                                "`topology.allowed_cycles` 期望列表的列表"));
                    }
                }
                default -> {
                    ok = false;
                    diagnostics.add(Diagnostic.error("UY002", entry.keySpan(),
                                    "`topology` 没有字段 `" + entry.key() + "`")
                            .withHint("可用字段: allowed_cycles, allowed_orphans, disabled"));
                }
            }
        }

        return ok ? new TopologyConfig(List.copyOf(allowedCycles), Set.copyOf(allowedOrphans), disabled)
                : TopologyConfig.empty();
    }

    private static boolean readBool(YamlEntry entry, List<Diagnostic> diagnostics) {
        if (entry.value() instanceof YamlScalar scalar && scalar.value() instanceof Boolean value) {
            return value;
        }
        diagnostics.add(Diagnostic.error("UY004", entry.value().span(),
                "`topology.disabled` 期望布尔值"));
        return false;
    }
}
