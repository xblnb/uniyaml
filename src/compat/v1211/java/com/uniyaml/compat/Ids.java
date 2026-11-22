package com.uniyaml.compat;

import net.minecraft.resources.ResourceLocation;

/** Resource id helpers that work on both target versions. */
public final class Ids {

    private Ids() {
    }

    public static ResourceLocation parse(String text) {
        return ResourceLocation.parse(text);
    }

    public static ResourceLocation of(String namespace, String path) {
        return ResourceLocation.fromNamespaceAndPath(namespace, path);
    }

    public static ResourceLocation tryParse(String text) {
        return ResourceLocation.tryParse(text);
    }
}
