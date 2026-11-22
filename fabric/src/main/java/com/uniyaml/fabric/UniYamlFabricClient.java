package com.uniyaml.fabric;

import com.uniyaml.platform.CommonHooks;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.minecraft.server.packs.PackType;

/** Fabric client entry point. */
public final class UniYamlFabricClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        // Pre-generate: resources have not been read yet.
        com.uniyaml.script.ScriptManager.INSTANCE.reload(null, null, false);

        ResourceManagerHelper.get(PackType.CLIENT_RESOURCES)
                .registerReloadListener(new FabricReloadListener(
                        new com.uniyaml.client.ClientScriptReloadListener()));

        UniYamlFabric.LOGGER.info("UniYAML: Fabric 客户端入口初始化（模型/语言由脚本生成）");
    }
}
