package com.uniyaml.forge;

import com.uniyaml.pack.ScriptPackResources;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraftforge.event.AddPackFindersEvent;

/** Forge pack registration. */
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
