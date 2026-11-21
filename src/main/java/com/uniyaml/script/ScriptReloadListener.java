package com.uniyaml.script;

import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;

import com.mojang.logging.LogUtils;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

import org.slf4j.Logger;

/**
 * 把脚本重载挂进 Minecraft 的资源重载流程，这样原版 {@code /reload} 也会带上脚本。
 *
 * <p>关键细节：NeoForge 把 mod 监听器<b>追加在原版监听器之后</b>
 * （{@code new ArrayList<>(listeners())} 再 {@code addAll}），所以本监听器执行时
 * 配方管理器已经读完数据了。如果这次重载真的改了内容，就再触发一次资源重载——
 * 第二次读到的才是新内容。用内容哈希判断，避免无意义的重复重载。</p>
 */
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

        // 我们自己触发的资源重载会预先打标记：只需刷新数据，不必再跑一遍运行时指令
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

        // 配方移除由 tick 代际检测驱动（RecipeRemover.onServerTick），
        // 不在这里做——监听器顺序与跨 tick 重载都不可靠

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
