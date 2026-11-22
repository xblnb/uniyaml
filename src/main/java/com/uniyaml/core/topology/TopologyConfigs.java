package com.uniyaml.core.topology;

/** Parsed topology exceptions. */
public final class TopologyConfigs {

    public static final TopologyConfigs INSTANCE = new TopologyConfigs();

    private volatile TopologyConfig config = TopologyConfig.empty();

    private TopologyConfigs() {
    }

    public TopologyConfig get() {
        return config;
    }

    public void set(TopologyConfig config) {
        this.config = config == null ? TopologyConfig.empty() : config;
    }
}
