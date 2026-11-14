package com.uniyaml.fabric;

import com.uniyaml.platform.CommonHooks;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.minecraft.server.packs.PackType;

/**
 * Fabric 客户端入口：让模型/语言也由脚本生成。
 *
 * <p>和 NeoForge 侧同一策略：在注册重载监听器之前先跑一遍脚本（不执行运行时指令），
 * 这样第一次资源重载就能读到文件，不会缺一轮模型。</p>
 */
public final class UniYamlFabricClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        // 预生成：此时资源还没开始读
        com.uniyaml.script.ScriptManager.INSTANCE.reload(null, null, false);

        ResourceManagerHelper.get(PackType.CLIENT_RESOURCES)
                .registerReloadListener(new FabricReloadListener(
                        new com.uniyaml.client.ClientScriptReloadListener()));

        UniYamlFabric.LOGGER.info("UniYAML: Fabric 客户端入口初始化（模型/语言由脚本生成）");
    }
}
