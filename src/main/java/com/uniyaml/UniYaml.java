package com.uniyaml;

import com.mojang.logging.LogUtils;
import com.uniyaml.neoforge.NeoForgePlatform;
import com.uniyaml.platform.Platforms;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import org.slf4j.Logger;

/**
 * UniYAML 主入口（NeoForge）。
 *
 * <p>只做两件事：登记平台实现、触发启动期内容注册。其余逻辑都在
 * {@link com.uniyaml.platform.CommonHooks} 与 core 里，Fabric / Forge 的入口类
 * 只需要换成各自的加载器 API。</p>
 */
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
