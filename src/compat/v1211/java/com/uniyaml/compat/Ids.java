package com.uniyaml.compat;

import net.minecraft.resources.ResourceLocation;

/**
 * 资源 id 的版本差异适配。
 *
 * <p>1.21 起 {@code ResourceLocation} 的构造器变成私有，统一用
 * {@code parse} / {@code fromNamespaceAndPath}；1.20.1 还是公开构造器。
 * 共享代码只调这里，别再直接写 {@code new ResourceLocation(...)}。</p>
 */
public final class Ids {

    private Ids() {
    }

    public static ResourceLocation parse(String text) {
        return ResourceLocation.parse(text);
    }

    public static ResourceLocation of(String namespace, String path) {
        return ResourceLocation.fromNamespaceAndPath(namespace, path);
    }

    /** 两版都有。 */
    public static ResourceLocation tryParse(String text) {
        return ResourceLocation.tryParse(text);
    }
}
