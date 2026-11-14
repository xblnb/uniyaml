package com.uniyaml.fabric;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

import net.fabricmc.fabric.api.resource.IdentifiableResourceReloadListener;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.ProfilerFiller;

/** 把加载器无关的重载监听器包装成 Fabric 认得的形式。 */
public final class FabricReloadListener implements IdentifiableResourceReloadListener {

    private final PreparableReloadListener delegate;

    public FabricReloadListener(PreparableReloadListener delegate) {
        this.delegate = delegate;
    }

    @Override
    public ResourceLocation getFabricId() {
        return ResourceLocation.fromNamespaceAndPath(UniYamlFabric.MOD_ID, "scripts");
    }

    @Override
    public CompletableFuture<Void> reload(PreparationBarrier barrier, ResourceManager resources,
                                          ProfilerFiller preparationsProfiler, ProfilerFiller reloadProfiler,
                                          Executor backgroundExecutor, Executor gameExecutor) {
        return delegate.reload(barrier, resources, preparationsProfiler, reloadProfiler,
                backgroundExecutor, gameExecutor);
    }
}
