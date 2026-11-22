package com.uniyaml.script;

import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;

import com.mojang.logging.LogUtils;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

import org.slf4j.Logger;

/** Hooks script loading into the resource reload. */
public final class ScriptReloadListener extends SimplePreparableReloadListener<Void> {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final AtomicBoolean FOLLOW_UP = new AtomicBoolean();

    @Override
    protected Void prepare(ResourceManager resourceManager, ProfilerFiller profiler) {
        return null;
    }

    @Override
    protected void apply(Void unused, ResourceManager resourceManager, ProfilerFiller profiler) {
        MinecraftServer server = com.uniyaml.platform.Platforms.get().currentServer();
        if (server == null) {
            LOGGER.info("UniYAML: 重载监听器跳过（服务端尚未就绪）");
            return;
        }

        // Our own reload is pre-marked: refresh data, do not run runtime directives again.
        boolean skipHandlers = ScriptManager.consumeHandlerSuppression();
        Path contracts = com.uniyaml.platform.Platforms.get().configDir()
                .resolve("uniyaml/contracts");
        boolean noContracts = true;
        if (java.nio.file.Files.isDirectory(contracts)) {
            try (var stream = java.nio.file.Files.list(contracts)) {
                noContracts = stream.noneMatch(file -> file.toString().endsWith(".json"));
            } catch (Exception ignored) {
                noContracts = true;
            }
        }
        com.uniyaml.core.contract.ContractLibrary.INSTANCE.setLenient(noContracts);
        ScriptManager.ReloadResult result = ScriptManager.INSTANCE.reload(server, null, !skipHandlers);

        // Not here: listener order and cross-tick reloads are unreliable.

        if (skipHandlers || !result.contentChanged() || !FOLLOW_UP.compareAndSet(false, true)) {
            return;
        }

        LOGGER.info("UniYAML: 内容有变化，追加一次资源重载以让原版监听器读到新数据");
        server.execute(() -> {
            try {
                ScriptManager.requestHandlerSuppression();
                server.reloadResources(server.getPackRepository().getSelectedIds());
            } catch (Exception e) {
                LOGGER.error("UniYAML: 追加资源重载失败", e);
            } finally {
                FOLLOW_UP.set(false);
            }
        });
    }
}
