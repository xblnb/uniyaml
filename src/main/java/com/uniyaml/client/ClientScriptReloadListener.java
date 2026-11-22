package com.uniyaml.client;

import java.util.concurrent.atomic.AtomicBoolean;

import com.mojang.logging.LogUtils;
import com.uniyaml.script.ScriptManager;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.Logger;

/**
 * 客户端资源重载监听器：让物品模型、语言等在客户端也由脚本生成。
 *
 * <p>客户端没有服务端实例，所以 {@link ScriptManager#reload} 用 null 调用；
 * 日志/绑定的处理器不依赖服务端，数据类指令照常生成资源。</p>
 *
 * <p>客户端的 mod 监听器同样排在原版（模型、语言）之后，因此首次生成资源后
 * 需要再触发一次 {@code reloadResourcePacks()}，让模型管理器读到新文件。</p>
 */
public final class ClientScriptReloadListener extends SimplePreparableReloadListener<Void> {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final AtomicBoolean FOLLOW_UP = new AtomicBoolean();

    @Override
    protected Void prepare(ResourceManager resourceManager, ProfilerFiller profiler) {
        return null;
    }

    @Override
    protected void apply(Void ignored, ResourceManager resourceManager, ProfilerFiller profiler) {
        boolean skipHandlers = ScriptManager.consumeHandlerSuppression();
        ScriptManager.ReloadResult result = ScriptManager.INSTANCE.reload(null, null, !skipHandlers);

        if (skipHandlers || !result.contentChanged() || !FOLLOW_UP.compareAndSet(false, true)) {
            return;
        }

        LOGGER.info(com.uniyaml.core.Docs.fmt("UniYAML: 客户端脚本已生成资源，追加一次资源重载以让模型管理器读到", "UniYAML: client resources regenerated; reloading once so the model manager sees them"));
        Minecraft.getInstance().execute(() -> {
            try {
                ScriptManager.requestHandlerSuppression();
                Minecraft.getInstance().reloadResourcePacks();
            } catch (Exception e) {
                LOGGER.error(com.uniyaml.core.Docs.fmt("UniYAML: 客户端追加资源重载失败", "UniYAML: client follow-up reload failed"), e);
            } finally {
                FOLLOW_UP.set(false);
            }
        });
    }
}
