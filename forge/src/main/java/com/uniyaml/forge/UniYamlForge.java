package com.uniyaml.forge;

import com.uniyaml.UniYamlCommon;
import com.uniyaml.platform.Platforms;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

/**
 * Forge entry point.
 *
 * <p>Only package names and registration differ from NeoForge's entry: compilation,
 * packs, commands, reloads and events all reuse the shared code.</p>
 */
@Mod(UniYamlCommon.MOD_ID)
public final class UniYamlForge {

    public UniYamlForge() {
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
        ForgePlatform platform = new ForgePlatform();
        Platforms.set(platform);
        platform.init(modBus);
    }
}
