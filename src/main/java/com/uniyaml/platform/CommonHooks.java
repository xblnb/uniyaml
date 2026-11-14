package com.uniyaml.platform;

import com.mojang.brigadier.CommandDispatcher;
import com.uniyaml.command.UniYamlCommand;
import com.uniyaml.script.ScriptManager;
import com.uniyaml.script.ScriptReloadListener;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.PreparableReloadListener;

/**
 * 加载器无关的接线点：三个加载器的入口类都只调用这里。
 *
 * <p>这样"命令注册、首帧加载、资源重载监听器"这三段逻辑只写一次，
 * 各平台适配层不需要复制粘贴。</p>
 */
public final class CommonHooks {

    private CommonHooks() {
    }

    /** 注册 {@code /uniyaml ...}。Brigadier 与命令类三家通用。 */
    public static void registerCommands(CommandDispatcher<CommandSourceStack> dispatcher) {
        UniYamlCommand.register(dispatcher);
    }

    /** 服务端启动完成：资源重载已经跑过的话就不重复加载，然后派发 {@code server.started}。 */
    public static void onServerStarted(MinecraftServer server) {
        if (!ScriptManager.INSTANCE.isLoaded()) {
            ScriptManager.INSTANCE.reload(server);
        }
        com.uniyaml.runtime.EventRuntime.dispatch("server.started", java.util.Map.of(), null, null);
    }

    /** 资源重载监听器实例；各平台把它挂到自己的重载流程里。 */
    public static PreparableReloadListener reloadListener() {
        return new ScriptReloadListener();
    }
}
