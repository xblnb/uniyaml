package com.uniyaml.core.topology;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Topology exceptions. */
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
