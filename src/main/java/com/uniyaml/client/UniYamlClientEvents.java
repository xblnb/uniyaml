package com.uniyaml.client;

import com.uniyaml.UniYamlCommon;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;

@EventBusSubscriber(modid = UniYamlCommon.MOD_ID, value = Dist.CLIENT,
        bus = EventBusSubscriber.Bus.MOD)
public final class UniYamlClientEvents {

    private UniYamlClientEvents() {
    }

    @SubscribeEvent
    public static void onRegisterClientReloadListeners(RegisterClientReloadListenersEvent event) {
        com.uniyaml.script.ScriptManager.INSTANCE.reload(null, null, false);
        com.uniyaml.platform.NameDump.write(
                com.uniyaml.platform.Platforms.get().configDir().resolve("uniyaml"),
                net.minecraft.client.Minecraft.getInstance().getLanguageManager().getSelected());
        com.uniyaml.platform.ClientAssetsDump.write(
                com.uniyaml.platform.Platforms.get().configDir().resolve("uniyaml"));
        event.registerReloadListener(new ClientScriptReloadListener());
    }
}
