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

    /**
     * 服务端启动完成：资源重载已经跑过的话就不重复加载，然后派发 {@code server.started}。
     *
     * <p>专服启动时第一次资源重载发生在服务端实例可用之前，脚本监听器会跳过；
     * 所以这里加载完脚本后如果产生了内容，必须再触发一次资源重载，
     * 否则配方管理器读到的还是空包。</p>
     */
    public static void onServerStarted(MinecraftServer server) {
        // 先导出注册表快照：后续脚本重载的引用校验要用它
        com.uniyaml.platform.RegistryDump.write(server);

        // 先载入持久变量：server.started 的条件可能就要用它们
        com.uniyaml.runtime.VariableStore.load(server);

        ScriptManager.ReloadResult result = null;
        if (!ScriptManager.INSTANCE.isLoaded()) {
            result = ScriptManager.INSTANCE.reload(server);
        }

        if (result != null && result.contentChanged()) {
            com.uniyaml.UniYamlCommon.LOGGER.info("UniYAML: 触发启动后资源重载（{} 个数据包文件）",
                    com.uniyaml.core.ScriptData.INSTANCE.size());
            ScriptManager.requestHandlerSuppression();
            try {
                server.reloadResources(server.getPackRepository().getSelectedIds())
                        .whenComplete((ignored, error) -> {
                            if (error != null) {
                                com.uniyaml.UniYamlCommon.LOGGER.error("UniYAML: 资源重载失败", error);
                            } else {
                                com.uniyaml.UniYamlCommon.LOGGER.info("UniYAML: 资源重载完成");
                            }
                        });
            } catch (Exception e) {
                com.uniyaml.UniYamlCommon.LOGGER.error("UniYAML: 资源重载调用异常", e);
            }
        }

        com.uniyaml.runtime.EventRuntime.dispatch("server.started", java.util.Map.of(), null, null);
    }

    /** 资源重载监听器实例；各平台把它挂到自己的重载流程里。 */
    public static PreparableReloadListener reloadListener() {
        return new ScriptReloadListener();
    }
}
