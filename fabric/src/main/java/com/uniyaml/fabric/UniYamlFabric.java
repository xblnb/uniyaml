package com.uniyaml.fabric;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.uniyaml.core.content.ContentBootstrap;
import com.uniyaml.platform.CommonHooks;
import com.uniyaml.platform.Platforms;
import com.uniyaml.script.StartupContent;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.minecraft.server.packs.PackType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Fabric mod entry point. */
public final class UniYamlFabric implements ModInitializer {

    public static final Logger LOGGER = LoggerFactory.getLogger("uniyaml");
    public static final String MOD_ID = "uniyaml";

    private static final FabricPlatform PLATFORM = new FabricPlatform();

    @Override
    public void onInitialize() {
        Platforms.set(PLATFORM);
        // Datapack syntax follows the real game version (1.20.1 plural dirs + item, 1.21.1 singular + id).
        CommonHooks.detectTargetVersion();
        LOGGER.info("UniYAML: Fabric 入口初始化（目标 {}）",
                com.uniyaml.core.McVersion.current().id());

        Path scripts = PLATFORM.configDir().resolve("uniyaml/scripts");
        try {
            Files.createDirectories(scripts);
        } catch (Exception e) {
            LOGGER.error("UniYAML: 无法创建脚本目录 {}", scripts, e);
        }

        ContentBootstrap.Content content = ContentBootstrap.load(scripts);
        StartupContent.set(content);
        content.diagnostics().stream().filter(d -> d.isError())
                .forEach(d -> LOGGER.error("UniYAML 启动期脚本错误: {} {}", d.code(), d.message()));
        PLATFORM.registerContent(List.copyOf(content.items().values()),
                List.copyOf(content.blocks().values()));

        // blocks_patch: the getter intercepts in BlockStateBaseMixin read this map.
        com.uniyaml.runtime.BlockPatches.apply(
                com.uniyaml.platform.BlockPatchBootstrap.load(scripts));

        ResourceManagerHelper.get(PackType.SERVER_DATA)
                .registerReloadListener(new FabricReloadListener(CommonHooks.reloadListener()));

        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            PLATFORM.server(server);
            CommonHooks.onServerStarted(server);
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server ->
                com.uniyaml.runtime.VariableStore.save());

        // Per tick: recipe-removal generation check and variable flush (same logic as NeoForge).
        ServerTickEvents.END_SERVER_TICK.register(server ->
                com.uniyaml.platform.TickWork.run(server));

        CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) ->
                CommonHooks.registerCommands(dispatcher));

        FabricEvents.register();
    }

    public static Map<String, Object> playerValues(net.minecraft.server.level.ServerPlayer player) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("player.name", player.getGameProfile().getName());
        values.put("player.health", (double) player.getHealth());
        values.put("player.level", (double) player.experienceLevel);
        return values;
    }
}
