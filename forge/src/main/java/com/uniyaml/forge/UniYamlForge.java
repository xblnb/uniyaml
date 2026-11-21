package com.uniyaml.forge;

import com.uniyaml.UniYamlCommon;
import com.uniyaml.platform.Platforms;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

/**
 * Forge 入口。
 *
 * <p>与 NeoForge 侧的差别只在包名与注册方式（{@code DeferredRegister} 是 Forge 版，
 * 没有 {@code DeferredRegister.Items/Blocks} 辅助类）；脚本编译、数据包、命令、
 * 重载、事件全部复用共享代码。</p>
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
