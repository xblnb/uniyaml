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

/**
 * Fabric 入口。
 *
 * <p>与 NeoForge 侧的差异只有三处：立即注册、资源重载监听器用 Fabric API 挂、
 * 生命周期用 Fabric 事件。其余（编译、命令、数据包、热重载）全部共享。</p>
 */
public final class UniYamlFabric implements ModInitializer {

    public static final Logger LOGGER = LoggerFactory.getLogger("uniyaml");
    public static final String MOD_ID = "uniyaml";

    private static final FabricPlatform PLATFORM = new FabricPlatform();

    @Override
    public void onInitialize() {
        Platforms.set(PLATFORM);
        // 数据包语法按真实游戏版本走（1.20.1 复数目录 + item 字段，1.21.1 单数 + id）
        CommonHooks.detectTargetVersion();
        LOGGER.info("UniYAML: Fabric 入口初始化（目标 {}）",
                com.uniyaml.core.McVersion.current().id());

        // 1) 启动期内容：编译脚本并立即注册物品/方块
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

        // 2) 资源重载监听器（脚本编译 + 数据包生成）
        ResourceManagerHelper.get(PackType.SERVER_DATA)
                .registerReloadListener(new FabricReloadListener(CommonHooks.reloadListener()));

        // 3) 生命周期
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            PLATFORM.server(server);
            CommonHooks.onServerStarted(server);
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server ->
                com.uniyaml.runtime.VariableStore.save());

        // 每 tick：配方移除的代际检测 + 变量落盘（与 NeoForge 侧同一套逻辑）
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            com.uniyaml.platform.RecipeDump.tick(server);   // 删除前快照
            com.uniyaml.script.RecipeRemover.onServerTick(server);
            com.uniyaml.runtime.VariableStore.flushIfDirty();
        });

        // 4) 命令（Brigadier 通用）
        CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) ->
                CommonHooks.registerCommands(dispatcher));

        // 5) 事件接线
        FabricEvents.register();
    }

    static Map<String, Object> playerValues(net.minecraft.server.level.ServerPlayer player) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("player.name", player.getGameProfile().getName());
        values.put("player.health", (double) player.getHealth());
        values.put("player.level", (double) player.experienceLevel);
        return values;
    }
}
