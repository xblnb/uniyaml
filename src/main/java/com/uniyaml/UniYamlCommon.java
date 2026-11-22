package com.uniyaml;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

/** Common mod entry point and logger. */
public final class UniYamlCommon {

    public static final String MOD_ID = "uniyaml";

    public static final Logger LOGGER = LogUtils.getLogger();

    private UniYamlCommon() {
    }
}
