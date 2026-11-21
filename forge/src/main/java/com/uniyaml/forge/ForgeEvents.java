package com.uniyaml.forge;

import com.uniyaml.platform.CommonHooks;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import com.uniyaml.UniYamlCommon;

/** Forge 游戏总线接线：把加载器事件转发给 {@link CommonHooks}。 */
@Mod.EventBusSubscriber(modid = UniYamlCommon.MOD_ID)
public final class ForgeEvents {

    private ForgeEvents() {
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        CommonHooks.registerCommands(event.getDispatcher());
    }

    /** 让原版 {@code /reload} 也重载脚本。 */
    @SubscribeEvent
    public static void onAddReloadListener(AddReloadListenerEvent event) {
        event.addListener(CommonHooks.reloadListener());
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        CommonHooks.onServerStarted(event.getServer());
    }

    /**
     * 每 tick：配方快照（删除前）+ 配方移除的代际检测 + 持久变量落盘。
     *
     * <p>与 NeoForge 的 {@code ServerTickEvent.Post}、Fabric 的
     * {@code END_SERVER_TICK} 是同一段逻辑。</p>
     */
    @SubscribeEvent
    public static void onServerTick(net.minecraftforge.event.TickEvent.ServerTickEvent event) {
        if (event.phase != net.minecraftforge.event.TickEvent.Phase.END) {
            return;
        }
        var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server == null) {
            return;
        }
        com.uniyaml.platform.RecipeDump.tick(server);
        com.uniyaml.script.RecipeRemover.onServerTick(server);
        com.uniyaml.runtime.VariableStore.flushIfDirty();
    }
}
