package com.uniyaml;

import com.mojang.logging.LogUtils;
import com.uniyaml.neoforge.NeoForgePlatform;
import com.uniyaml.platform.Platforms;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import org.slf4j.Logger;

/** NeoForge entry: binds the platform and registers startup content. */
@Mod(UniYaml.MOD_ID)
public class UniYaml {

    public static final String MOD_ID = UniYamlCommon.MOD_ID;

    public static final Logger LOGGER = LogUtils.getLogger();

    public UniYaml(IEventBus modEventBus, ModContainer modContainer) {
        NeoForgePlatform platform = new NeoForgePlatform();
        Platforms.set(platform);
        platform.init(modEventBus);

        LOGGER.info("UniYAML initializing (neoforge)");
    }
}
