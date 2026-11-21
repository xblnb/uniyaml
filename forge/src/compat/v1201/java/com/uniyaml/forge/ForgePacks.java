package com.uniyaml.forge;

import com.uniyaml.pack.ScriptPackResources;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraftforge.event.AddPackFindersEvent;

/**
 * 1.20.1 的虚拟包注入。
 *
 * <p>Forge 的 {@code AddPackFindersEvent} 只接受 {@code RepositorySource}；
 * 包本身用 {@code Pack.readMetaAndCreate}（元数据由 {@link ScriptPackResources} 提供）。
 * 1.21.1 的 Forge 改成了 {@code PackLocationInfo} + {@code PackSelectionConfig}，
 * 那份实现在 compat/v1211。</p>
 */
public final class ForgePacks {

    private ForgePacks() {
    }

    public static void onAddPackFinders(AddPackFindersEvent event) {
        event.addRepositorySource(packs -> packs.accept(Pack.readMetaAndCreate(
                "uniyaml_scripts",
                Component.literal("UniYAML scripts"),
                true,
                id -> ScriptPackResources.create(event.getPackType()),
                event.getPackType(),
                Pack.Position.TOP,
                PackSource.BUILT_IN)));
    }
}
