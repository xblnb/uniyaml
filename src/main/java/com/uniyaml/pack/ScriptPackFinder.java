package com.uniyaml.pack;

import java.util.Optional;

import com.mojang.logging.LogUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.neoforged.neoforge.event.AddPackFindersEvent;
import org.slf4j.Logger;

/**
 * 把脚本包注册成"永远启用、置顶"的仓库来源。
 *
 * <p>数据包和资源包各注册一次（{@link AddPackFindersEvent} 会按包类型触发两次），
 * 两者读的是同一份 {@code ScriptData}，只是按 data/ 与 assets/ 分开暴露。</p>
 */
public final class ScriptPackFinder {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String PACK_ID = "uniyaml_scripts";

    private ScriptPackFinder() {
    }

    public static void onAddPackFinders(AddPackFindersEvent event) {
        PackType type = event.getPackType();

        PackLocationInfo location = new PackLocationInfo(
                PACK_ID, Component.literal("UniYAML 脚本"), PackSource.DEFAULT, Optional.empty());

        Pack.ResourcesSupplier supplier = new Pack.ResourcesSupplier() {
            @Override
            public PackResources openPrimary(PackLocationInfo packLocation) {
                return new ScriptPackResources(packLocation, type);
            }

            @Override
            public PackResources openFull(PackLocationInfo packLocation, Pack.Metadata metadata) {
                return new ScriptPackResources(packLocation, type);
            }
        };

        // required=true：始终启用；TOP：优先级高于普通数据包
        Pack pack = Pack.readMetaAndCreate(location, supplier, type,
                new PackSelectionConfig(true, Pack.Position.TOP, true));

        if (pack == null) {
            LOGGER.warn("UniYAML: 脚本包创建失败（pack.mcmeta 缺失？）");
            return;
        }

        event.addRepositorySource(consumer -> consumer.accept(pack));
        LOGGER.info("UniYAML: 已挂载脚本{}包", type == PackType.SERVER_DATA ? "数据" : "资源");
    }
}
