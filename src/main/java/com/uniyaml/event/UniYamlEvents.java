package com.uniyaml.event;

import com.uniyaml.UniYamlCommon;
import com.uniyaml.platform.CommonHooks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

@EventBusSubscriber(modid = UniYamlCommon.MOD_ID)
public final class UniYamlEvents {

    private UniYamlEvents() {
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        CommonHooks.registerCommands(event.getDispatcher());
    }

    @SubscribeEvent
    public static void onAddReloadListener(AddReloadListenerEvent event) {
        event.addListener(CommonHooks.reloadListener());
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        // Probe and write fresh contracts before loading scripts, otherwise the first start validates
        // against last round contracts. Contract generation stays an explicit command.
        CommonHooks.onServerStarted(event.getServer());
    }
}
