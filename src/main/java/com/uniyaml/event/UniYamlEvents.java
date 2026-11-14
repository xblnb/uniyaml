package com.uniyaml.event;

import com.uniyaml.UniYaml;
import com.uniyaml.command.UniYamlCommand;
import com.uniyaml.script.ScriptManager;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/**
 * 挂到 NeoForge 事件总线上的入口。
 *
 * <p>脚本加载时机：服务端启动完成后首次加载；之后用 {@code /uniyaml reload} 手动重载。
 * 等到接入数据包重载时，再改挂 {@code AddReloadListenerEvent} 与 {@code /reload} 联动。</p>
 */
@EventBusSubscriber(modid = UniYaml.MOD_ID)
public final class UniYamlEvents {

    private UniYamlEvents() {
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        UniYamlCommand.register(event.getDispatcher());
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        ScriptManager.INSTANCE.reload(event.getServer());
    }
}
