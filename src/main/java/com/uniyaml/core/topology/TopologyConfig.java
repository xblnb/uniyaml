package com.uniyaml.core.topology;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 拓扑分析的例外配置：哪些环是设计意图、哪些孤儿产物是可接受的。
 *
 * <p>科技整合包里"机器 A 需要 B 的产物、B 又需要 A 的产物"经常是故意的闭环，
 * 不做例外机制的话这个功能会变成误报机器，用户第一件事就是关掉它。</p>
 */
public record TopologyConfig(List<List<String>> allowedCycles, Set<String> allowedOrphans,
                             boolean disabled) {

    public static TopologyConfig empty() {
        return new TopologyConfig(List.of(), Set.of(), false);
    }

    public boolean cycleAllowed(List<String> cycle) {
        if (allowedCycles.isEmpty()) {
            return false;
        }
        Set<String> actual = new LinkedHashSet<>(cycle);
        for (List<String> allowed : allowedCycles) {
            if (allowed.size() == actual.size() && actual.containsAll(allowed)) {
                return true;
            }
        }
        return false;
    }

    public boolean orphanAllowed(String item) {
        return allowedOrphans.contains(item);
    }
}
