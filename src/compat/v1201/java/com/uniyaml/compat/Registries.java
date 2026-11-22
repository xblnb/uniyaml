package com.uniyaml.compat;

import java.util.Optional;

import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;

/** Registry lookups that differ between target versions. */
public final class Registries {

    private Registries() {
    }

    public static <T> Optional<Holder.Reference<T>> holder(Registry<T> registry, ResourceLocation id) {
        return registry.getHolder(ResourceKey.create(registry.key(), id));
    }
}
