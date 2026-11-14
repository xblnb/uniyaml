package com.uniyaml.event;

import com.uniyaml.UniYaml;
import com.uniyaml.command.UniYamlCommand;
import com.uniyaml.script.ScriptManager;
import com.uniyaml.script.ScriptReloadListener;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/**
 * 游戏总线上的事件：命令注册、资源重载、服务端启动。
 *
 * <p>脚本的首选加载时机是资源重载（服务端启动过程中就会经历一次），
 * 所以 {@link ServerStartedEvent} 只在"还没加载过"时兜底。</p>
 */
@EventBusSubscriber(modid = UniYaml.MOD_ID)
public final class UniYamlEvents {

    private UniYamlEvents() {
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        UniYamlCommand.register(event.getDispatcher());
    }

    /** 让原版 {@code /reload} 也重载脚本。 */
    @SubscribeEvent
    public static void onAddReloadListener(AddReloadListenerEvent event) {
        event.addListener(new ScriptReloadListener());
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        if (!ScriptManager.INSTANCE.isLoaded()) {
            ScriptManager.INSTANCE.reload(event.getServer());
        }
    }
}
