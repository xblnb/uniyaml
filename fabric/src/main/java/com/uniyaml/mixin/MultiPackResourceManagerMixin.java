package com.uniyaml.mixin;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.uniyaml.pack.ScriptPackResources;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Fabric 侧的资源包注入：把脚本生成的虚拟包放到资源管理器最前面。
 *
 * <p>Fabric 没有 NeoForge 的 {@code AddPackFindersEvent}，所以只能改资源管理器
 * 的构造参数。放在最前面是为了让脚本生成的内容能覆盖原版/模组同名资源
 * （配方覆盖就靠这个）。</p>
 */
@Mixin(MultiPackResourceManager.class)
public class MultiPackResourceManagerMixin {

    @ModifyVariable(method = "<init>", at = @At("HEAD"), argsOnly = true, index = 2)
    private static List<PackResources> uniyaml$injectScriptPack(List<PackResources> packs, PackType type) {
        List<PackResources> merged = new ArrayList<>(packs.size() + 1);
        merged.add(new ScriptPackResources(
                new PackLocationInfo("uniyaml_scripts", Component.literal("UniYAML scripts"),
                        PackSource.BUILT_IN, Optional.empty()),
                type));
        merged.addAll(packs);
        return merged;
    }
}
