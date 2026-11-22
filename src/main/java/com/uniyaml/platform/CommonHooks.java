package com.uniyaml.platform;

import java.nio.file.Path;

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
            com.uniyaml.platform.Platforms.get().markContractsApplied();
        }
        if (!ScriptManager.INSTANCE.isLoaded() || contractsRefreshed) {
            result = ScriptManager.INSTANCE.reload(server);
        }

        if (result != null && result.contentChanged()) {
            com.uniyaml.UniYamlCommon.LOGGER.info(com.uniyaml.core.Docs.fmt("UniYAML: 触发启动后资源重载（{} 个数据包文件）", "UniYAML: triggering post-startup reload ({} datapack files)"),
                    com.uniyaml.core.ScriptData.INSTANCE.size());
            ScriptManager.requestHandlerSuppression();
            try {
                server.reloadResources(server.getPackRepository().getSelectedIds())
                        .whenComplete((ignored, error) -> {
                            if (error != null) {
                                com.uniyaml.UniYamlCommon.LOGGER.error(com.uniyaml.core.Docs.fmt("UniYAML: 资源重载失败", "UniYAML: resource reload failed"), error);
                            } else {
                                com.uniyaml.UniYamlCommon.LOGGER.info(com.uniyaml.core.Docs.fmt("UniYAML: 资源重载完成", "UniYAML: resource reload complete"));
                            }
                        });
            } catch (Exception e) {
                com.uniyaml.UniYamlCommon.LOGGER.error(com.uniyaml.core.Docs.fmt("UniYAML: 资源重载调用异常", "UniYAML: resource reload threw an exception"), e);
            }
        }

        com.uniyaml.runtime.EventRuntime.dispatch("server.started", java.util.Map.of(), null, null);

        verifyWorldgen(server);
        precompileIfRequested(server);
    }

    /**
     * 真实运行验收：{@code -Duniyaml.validate=true}。
     *
     * <p>做强制的资源重载（保证游戏真的读了一遍我们生成的包），等它完成后：</p>
     * <ol>
     *   <li>把游戏自己日志里的相关/错误行原样打到控制台（也是 {@code last-run.log}）；</li>
     *   <li>把"我们生成的 id"与"游戏内存里真实存在的 id"做差集（配方/进度/战利品/标签）；</li>
     *   <li>按差集是否为空退出（0 / 2）。</li>
     * </ol>
     *
     * <p>判据是"游戏真的加载到了吗"，不是 codec 解析——codec 只能证形状，
     * 证不了标签、原料解析、撞 id、加载器条件与模组加载期改写。</p>
     */
    private static void precompileIfRequested(MinecraftServer server) {
        if (!Boolean.getBoolean("uniyaml.precompile") && !Boolean.getBoolean("uniyaml.validate")) {
            return;
        }
        var log = com.uniyaml.UniYamlCommon.LOGGER;
        long started = System.currentTimeMillis();
        log.info(com.uniyaml.core.Docs.fmt("UniYAML: 预编译模式（无客户端），加载完成后自动退出", "UniYAML: precompile mode (no client), exits after loading"));
        server.reloadResources(server.getPackRepository().getSelectedIds())
                .whenComplete((ignored, error) -> server.execute(() -> {
                    if (error != null) {
                        log.error(com.uniyaml.core.Docs.fmt("UniYAML: 资源重载失败", "UniYAML: resource reload failed"), error);
                    }
                    Path dir = Platforms.get().configDir().resolve("uniyaml");
                    RealRunReport.Report report = RealRunReport.build(server);
                    RealRunReport.write(dir, report);

                    // 只把"能指到我们源码"的结论打出来，格式与 lint 一致
                    String rendered = report.render();
                    if (rendered.isEmpty()) {
                        log.info(com.uniyaml.core.Docs.fmt("UniYAML: 没有指向我们脚本内容的游戏错误", "UniYAML: no game errors point at our scripts"));
                    } else {
                        log.info(com.uniyaml.core.Docs.fmt("UniYAML: === 游戏侧结论（与编辑器同一套 UY 码）===", "UniYAML: === game-side findings (same UY codes as the editor) ==="));
                        for (String line : rendered.split("\n")) {
                            log.info("UniYAML: {}", line);
                        }
                    }
                    log.info("UniYAML: {}；报告 {}，完整游戏日志 {}（我们不干预）",
                            report.summary(), dir.resolve("last-run.diag"), RealRunReport.logFile(server));
                    int code = report.ok() ? 0 : 2;
                    log.info(com.uniyaml.core.Docs.fmt("UniYAML: 预编译{}，退出码 {}", "UniYAML: precompile {}, exit code {}"), report.ok() ? com.uniyaml.core.Docs.fmt("通过", "passed") : com.uniyaml.core.Docs.fmt("失败", "failed"), code);
                    // 不调用 halt：halt 会 saveAllChunks。预编译用的是可丢弃的临时世界，
                    // 既不该写盘拖慢收尾，也不该留下任何存档。
                    log.info("UniYAML: precompile total {} ms",
                            System.currentTimeMillis() - started);
                    // System.exit 会跑 NeoForge/ModLauncher 的 shutdown hook，实测会挂住（进程不退）；
                    // 预编译要的是"立刻退"，所以把日志刷出去后强制 halt，不跑 hook、也不保存世界。
                    System.out.flush();
                    System.err.flush();
                    Runtime.getRuntime().halt(code);
                }));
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
                com.uniyaml.core.Docs.fmt("UniYAML: 世界生成已装载 configured_feature {}/{}、placed_feature {}/{}", "UniYAML: worldgen loaded configured_feature {}/{}, placed_feature {}/{}"),
                configured, ids.size(), placed, ids.size());

        if (configured < ids.size() || placed < ids.size()) {
            com.uniyaml.UniYamlCommon.LOGGER.warn(
                    com.uniyaml.core.Docs.fmt("UniYAML: 有世界生成特征没有进注册表，它们不会生成；", "UniYAML: some worldgen features are not in the registry; they will not generate; ")
                            + "先看启动日志里有没有 `Couldn't parse element` / `Unknown block` 之类的报错");
        }

        if ("fabric".equals(com.uniyaml.platform.Platforms.get().loaderId())) {
            com.uniyaml.UniYamlCommon.LOGGER.warn(
                    com.uniyaml.core.Docs.fmt("UniYAML: Fabric 不读取 neoforge:add_features；世界生成特征已生成，", "UniYAML: Fabric does not read neoforge:add_features; features were generated, ")
                            + com.uniyaml.core.Docs.fmt("但不会自动加入生物群系。可把 biomes 设为 false，再用 datapack: 自行接线", "but are not added to biomes; set biomes: false and wire them yourself with datapack:"));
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
                if (registry.get().containsKey(com.uniyaml.compat.Ids.parse(id))) {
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
