package com.uniyaml.mixin;

import java.util.ArrayList;
import java.util.List;

import com.uniyaml.pack.ScriptPackResources;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Puts the script-generated virtual pack first in the resource manager.
 *
 * <p>Fabric has no {@code AddPackFindersEvent}, so the constructor arguments are patched
 * instead; being first is what lets generated files override vanilla/mod resources.</p>
 */
@Mixin(MultiPackResourceManager.class)
public class MultiPackResourceManagerMixin {

    @ModifyVariable(method = "<init>", at = @At("HEAD"), argsOnly = true, index = 2)
    private static List<PackResources> uniyaml$injectScriptPack(List<PackResources> packs, PackType type) {
        List<PackResources> merged = new ArrayList<>(packs.size() + 1);
        // Constructor differences (no PackLocationInfo on 1.20.1) stay inside ScriptPackResources.
        merged.add(ScriptPackResources.create(type));
        merged.addAll(packs);
        return merged;
    }
}
