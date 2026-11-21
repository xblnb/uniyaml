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

    /**
     * 把真实游戏版本告诉核心层：数据包语法（目录名 / 物品栈字段 / 包格式号）跟着它走。
     *
     * <p>三个加载器的入口在第一帧就调用一次；认不出就保持默认（1.21.1）——
     * 宁可产出新格式，也不要在 1.20.1 上产出一半旧一半新的包。</p>
     */
    public static void detectTargetVersion() {
        try {
            String name = net.minecraft.SharedConstants.getCurrentVersion().getName();
            com.uniyaml.core.McVersion version = com.uniyaml.core.McVersion.of(name);
            if (version != null) {
                com.uniyaml.core.McVersion.current(version);
            }
        } catch (Throwable ignored) {
            // 版本探测失败不影响启动
        }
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
        onServerStarted(server, false);
    }

    public static void onServerStarted(MinecraftServer server, boolean contractsRefreshed) {
        // 先导出注册表快照：后续脚本重载的引用校验要用它
        com.uniyaml.platform.RegistryDump.write(server);
        com.uniyaml.platform.UniverseDump.write(server);

        // 先载入持久变量：server.started 的条件可能就要用它们
        com.uniyaml.runtime.VariableStore.load(server);

        ScriptManager.ReloadResult result = null;
        if (contractsRefreshed) {
            com.uniyaml.core.contract.ContractLibrary.INSTANCE.load(
                    com.uniyaml.platform.Platforms.get().configDir().resolve("uniyaml/contracts"));
            com.uniyaml.core.contract.ContractLibrary.INSTANCE.setLenient(false);
            com.uniyaml.probe.ContractProbeRunner.markApplied();
        }
        if (!ScriptManager.INSTANCE.isLoaded() || contractsRefreshed) {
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

        verifyWorldgen(server);
    }

    /**
     * 世界生成在服务器构造前就已读取，这里只做一件事：确认生成的特征真的进了注册表。
     *
     * <p>JSON 写错时原版只在启动日志里打一条解析错误，然后这个特征就静默不存在；
     * 把"应有几个 / 实际几个"直接打出来，避免以为生效了其实没生效。</p>
     */
    private static void verifyWorldgen(MinecraftServer server) {
        java.util.List<String> ids = com.uniyaml.script.StartupContent.get().worldgenIds();
        if (ids.isEmpty()) {
            return;
        }

        int configured = countRegistered(server, net.minecraft.core.registries.Registries.CONFIGURED_FEATURE, ids);
        int placed = countRegistered(server, net.minecraft.core.registries.Registries.PLACED_FEATURE, ids);
        com.uniyaml.UniYamlCommon.LOGGER.info(
                "UniYAML: 世界生成已装载 configured_feature {}/{}、placed_feature {}/{}",
                configured, ids.size(), placed, ids.size());

        if (configured < ids.size() || placed < ids.size()) {
            com.uniyaml.UniYamlCommon.LOGGER.warn(
                    "UniYAML: 有世界生成特征没有进注册表，它们不会生成；"
                            + "先看启动日志里有没有 `Couldn't parse element` / `Unknown block` 之类的报错");
        }

        if ("fabric".equals(com.uniyaml.platform.Platforms.get().loaderId())) {
            com.uniyaml.UniYamlCommon.LOGGER.warn(
                    "UniYAML: Fabric 不读取 neoforge:add_features；世界生成特征已生成，"
                            + "但不会自动加入生物群系。可把 biomes 设为 false，再用 datapack: 自行接线");
        }
    }

    private static <T> int countRegistered(MinecraftServer server,
                                           net.minecraft.resources.ResourceKey<net.minecraft.core.Registry<T>> key,
                                           java.util.List<String> ids) {
        var registry = server.registryAccess().registry(key);
        if (registry.isEmpty()) {
            return 0;
        }
        int found = 0;
        for (String id : ids) {
            try {
                if (registry.get().containsKey(net.minecraft.resources.ResourceLocation.parse(id))) {
                    found++;
                }
            } catch (Exception ignored) {
                // id 非法在编译期已经拦过，这里只做统计
            }
        }
        return found;
    }

    /** 资源重载监听器实例；各平台把它挂到自己的重载流程里。 */
    public static PreparableReloadListener reloadListener() {
        return new ScriptReloadListener();
    }
}
