package com.uniyaml;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

/**
 * 三个加载器共享的常量。
 *
 * <p>入口类（NeoForge 的 {@code @Mod}、Fabric 的 {@code ModInitializer}、
 * Forge 的 {@code @Mod}）各自不同，但 modid、日志、脚本目录这些是一致的。</p>
 */
public final class UniYamlCommon {

    public static final String MOD_ID = "uniyaml";

    public static final Logger LOGGER = LogUtils.getLogger();

    private UniYamlCommon() {
    }
}
