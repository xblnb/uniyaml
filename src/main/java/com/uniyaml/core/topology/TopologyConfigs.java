package com.uniyaml.core.topology;

/** 当前生效的拓扑例外配置（脚本里的 {@code topology:} 指令）。 */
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
