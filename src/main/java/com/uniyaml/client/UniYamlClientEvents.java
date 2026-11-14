package com.uniyaml.client;

import com.uniyaml.UniYamlCommon;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;

/** 客户端专用接线：预生成资源 + 注册资源重载监听器。 */
@EventBusSubscriber(modid = UniYamlCommon.MOD_ID, value = Dist.CLIENT,
        bus = EventBusSubscriber.Bus.MOD)
public final class UniYamlClientEvents {

    private UniYamlClientEvents() {
    }

    /**
     * 在注册重载监听器的时刻先跑一遍脚本（不执行运行时指令），把模型/语言提前生成好。
     * 这时资源还没开始读，所以第一次重载就能拿到文件；否则模型会缺一轮。
     */
    @SubscribeEvent
    public static void onRegisterClientReloadListeners(RegisterClientReloadListenersEvent event) {
        com.uniyaml.script.ScriptManager.INSTANCE.reload(null, null, false);
        event.registerReloadListener(new ClientScriptReloadListener());
    }
}
