package com.uniyaml.platform;

import java.nio.file.Path;

import com.mojang.brigadier.CommandDispatcher;
import com.uniyaml.command.UniYamlCommand;
import com.uniyaml.script.ScriptManager;
import com.uniyaml.script.ScriptReloadListener;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.PreparableReloadListener;

/** Shared hooks: reload bridging, version detection, precompile. */
public final class CommonHooks {

    private CommonHooks() {
    }

    public static void detectTargetVersion() {
        try {
            String name = net.minecraft.SharedConstants.getCurrentVersion().getName();
            com.uniyaml.core.McVersion version = com.uniyaml.core.McVersion.of(name);
            if (version != null) {
                com.uniyaml.core.McVersion.current(version);
            }
        } catch (Throwable ignored) {
        }
    }

    /**
     * Snapshot export writes roughly 16 MB (registry, names, universe, recipes), which costs about
     * a second per world join and is pointless when nothing changed. The registry signature is
     * compared with the last write first; a missing file always forces a fresh export.
     */
    private static void exportSnapshots(MinecraftServer server) {
        java.nio.file.Path configDir = com.uniyaml.platform.Platforms.get().configDir()
                .resolve("uniyaml");
        java.nio.file.Path marker = configDir.resolve(".snapshot-signature");
        String signature = snapshotSignature(server);
        try {
            if (java.nio.file.Files.isRegularFile(marker)
                    && signature.equals(java.nio.file.Files.readString(marker))
                    && java.nio.file.Files.isRegularFile(configDir.resolve("registry.json"))
                    && java.nio.file.Files.isRegularFile(configDir.resolve("recipes.json"))) {
                return;
            }
        } catch (Exception ignored) {
            // an unreadable marker just means "export again"
        }
        com.uniyaml.platform.RegistryDump.write(server);
        com.uniyaml.platform.UniverseDump.write(server);
        try {
            java.nio.file.Files.createDirectories(configDir);
            java.nio.file.Files.writeString(marker, signature);
        } catch (Exception ignored) {
        }
    }

    private static String snapshotSignature(MinecraftServer server) {
        return net.minecraft.core.registries.BuiltInRegistries.ITEM.size() + ":"
                + net.minecraft.core.registries.BuiltInRegistries.BLOCK.size() + ":"
                + net.minecraft.core.registries.BuiltInRegistries.FLUID.size() + ":"
                + server.registryAccess().registries().count() + ":"
                + server.getRecipeManager().getRecipes().size();
    }

    /**
     * Prints what the item patches actually became, so "did my patch land" is answerable from the
     * log without opening the game. Only the first few are shown to keep it quiet.
     */
    private static void logAppliedItemPatches() {
        try {
            var patches = ItemPatchBootstrap.load(
                    Platforms.get().configDir().resolve("uniyaml/scripts"));
            int shown = 0;
            for (var patch : patches) {
                if (shown >= 3) {
                    break;
                }
                shown++;
                if (patch.tag()) {
                    com.uniyaml.UniYamlCommon.LOGGER.info("UniYAML: items_patch {}（标签，应用到所有成员）", patch.id());
                    continue;
                }
                net.minecraft.resources.ResourceLocation id =
                        net.minecraft.resources.ResourceLocation.tryParse(patch.id());
                if (id == null) {
                    continue;
                }
                net.minecraft.world.item.Item item =
                        net.minecraft.core.registries.BuiltInRegistries.ITEM.get(id);
                net.minecraft.world.item.ItemStack probe = new net.minecraft.world.item.ItemStack(item);
                com.uniyaml.UniYamlCommon.LOGGER.info("UniYAML: items_patch {} -> stack={} damage={} rarity={}",
                        patch.id(), probe.getMaxStackSize(), probe.getMaxDamage(), probe.getRarity());
            }
        } catch (Throwable ignored) {
            // a missing snapshot of patches must never break startup
        }
    }

    public static void registerCommands(CommandDispatcher<CommandSourceStack> dispatcher) {
        UniYamlCommand.register(dispatcher);
    }

    /**
     * Server started: skip loading if the reload already ran, then dispatch {@code server.started}.
     *
     * <p>On a dedicated server the first reload happens before the instance exists and the script
     * listener is skipped; if loading produced content, trigger one more reload, otherwise
     * the recipe manager keeps reading an empty pack.</p>
     */
    public static void onServerStarted(MinecraftServer server) {
        onServerStarted(server, false);
    }

    public static void onServerStarted(MinecraftServer server, boolean contractsRefreshed) {
        // Export the snapshot first: reload-time reference checks use it.
        exportSnapshots(server);
        logAppliedItemPatches();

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
     * Precompile: {@code -Duniyaml.precompile=true}.
     *
     * <p>Forces a resource reload (so the game really reads our pack), then:</p>
     * <ol>
     *   <li>prints the relevant game log lines verbatim (also {@code last-run.log});</li>
     *   <li>diffs generated ids against ids the game really has (recipes/advancements/loot/tags);</li>
     *   <li>exits 0 or 2 depending on that diff.</li>
     * </ol>
     *
     * <p>The question is "did the game load it", not "is the JSON shaped right": a codec
     * cannot see tags, ingredient resolution, id clashes, loader conditions or mod rewrites.</p>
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
                    log.info("UniYAML: precompile total {} ms",
                            System.currentTimeMillis() - started);
                    // System.exit runs NeoForge shutdown hooks and hangs in practice, so flush and halt.
                    System.out.flush();
                    System.err.flush();
                    Runtime.getRuntime().halt(code);
                }));
    }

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
            }
        }
        return found;
    }

    public static PreparableReloadListener reloadListener() {
        return new ScriptReloadListener();
    }
}
