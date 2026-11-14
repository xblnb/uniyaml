package com.uniyaml;

import com.mojang.logging.LogUtils;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import org.slf4j.Logger;

/**
 * UniYAML 主入口。
 *
 * <p>这里只做最轻的初始化：脚本加载与命令注册都挂在事件总线上（见
 * {@link com.uniyaml.event.UniYamlEvents}），避免在模组构造期访问还未就绪的服务端。</p>
 */
@Mod(UniYaml.MOD_ID)
public class UniYaml {

    public static final String MOD_ID = "uniyaml";

    public static final Logger LOGGER = LogUtils.getLogger();

    public UniYaml(IEventBus modEventBus, ModContainer modContainer) {
        // 注册必须发生在模组构造期，所以这里先做一次启动期编译，只取物品/方块定义
        com.uniyaml.registry.Registrations.init(modEventBus);
        LOGGER.info("UniYAML initializing");
    }
}
