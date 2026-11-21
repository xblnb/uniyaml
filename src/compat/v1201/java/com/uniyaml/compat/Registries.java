package com.uniyaml.compat;

import java.util.Optional;

import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;

/** 按 id 查 holder：1.21 直接 {@code getHolder(id)}，1.20.1 要走 ResourceKey。 */
public final class Registries {

    private Registries() {
    }

    public static <T> Optional<Holder.Reference<T>> holder(Registry<T> registry, ResourceLocation id) {
        return registry.getHolder(ResourceKey.create(registry.key(), id));
    }
}
