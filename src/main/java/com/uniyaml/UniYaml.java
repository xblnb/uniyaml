package com.uniyaml;

import com.mojang.logging.LogUtils;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import org.slf4j.Logger;

/**
 * UniYAML 主入口。
 *
 * <p>后续的脚本加载、事件总线和注册钩子都从这里分发给各个子模块。</p>
 */
@Mod(UniYaml.MOD_ID)
public class UniYaml {
    public static final String MOD_ID = "uniyaml";
    public static final Logger LOGGER = LogUtils.getLogger();

    public UniYaml(IEventBus modEventBus, ModContainer modContainer) {
        LOGGER.info("UniYAML initializing (mc={})", modContainer.getModInfo().getVersion());
    }
}
