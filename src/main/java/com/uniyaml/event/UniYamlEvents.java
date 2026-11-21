package com.uniyaml.event;

import com.uniyaml.UniYamlCommon;
import com.uniyaml.platform.CommonHooks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/**
 * NeoForge 游戏总线接线：把加载器事件转发给 {@link CommonHooks}。
 *
 * <p>Fabric / Forge 的入口类会调用同样的三个钩子，共享代码不需要知道是哪个加载器。</p>
 */
@EventBusSubscriber(modid = UniYamlCommon.MOD_ID)
public final class UniYamlEvents {

    private UniYamlEvents() {
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        CommonHooks.registerCommands(event.getDispatcher());
    }

    /** 让原版 {@code /reload} 也重载脚本。 */
    @SubscribeEvent
    public static void onAddReloadListener(AddReloadListenerEvent event) {
        event.addListener(CommonHooks.reloadListener());
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        // 先探针并写入最新契约，再加载脚本；否则第一次启动会用上一轮旧契约校验，
        // 出现“codec 实测通过、契约却缺字段”的假象。
        boolean contractsRefreshed = com.uniyaml.probe.ContractProbeRunner.runIfConfigured(event.getServer());
        CommonHooks.onServerStarted(event.getServer(), contractsRefreshed);
    }
}
