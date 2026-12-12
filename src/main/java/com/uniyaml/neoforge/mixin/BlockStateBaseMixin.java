package com.uniyaml.neoforge.mixin;

import com.uniyaml.core.content.BlockPatch;
import com.uniyaml.runtime.BlockPatches;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * {@code blocks_patch:} on NeoForge: hardness, light and sound are read through these getters, so
 * intercepting them changes gameplay without re-registering the block.
 */
@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class BlockStateBaseMixin {

    private static boolean uniyaml$logged;

    @Inject(method = "getDestroySpeed", at = @At("HEAD"), cancellable = true)
    private void uniyaml$hardness(BlockGetter level, BlockPos pos, CallbackInfoReturnable<Float> cir) {
        BlockPatch patch = patch();
        if (patch != null && patch.hardness() != null) {
            cir.setReturnValue(patch.hardness());
        }
    }

    @Inject(method = "getLightEmission", at = @At("HEAD"), cancellable = true)
    private void uniyaml$light(CallbackInfoReturnable<Integer> cir) {
        BlockPatch patch = patch();
        if (patch != null && patch.light() != null) {
            cir.setReturnValue(patch.light());
        }
    }

    @Inject(method = "getSoundType", at = @At("HEAD"), cancellable = true)
    private void uniyaml$sound(CallbackInfoReturnable<SoundType> cir) {
        BlockPatch patch = patch();
        if (patch != null && patch.sound() != null) {
            SoundType sound = BlockPatches.sound(patch.sound());
            if (sound != null) {
                cir.setReturnValue(sound);
            }
        }
    }

    private BlockPatch patch() {
        BlockBehaviour.BlockStateBase self = (BlockBehaviour.BlockStateBase) (Object) this;
        BlockPatch found = BlockPatches.of(self.getBlock());
        if (found != null && !uniyaml$logged) {
            uniyaml$logged = true;
            com.uniyaml.UniYamlCommon.LOGGER.info("UniYAML: 方块补丁 getter 拦截已生效");
        }
        return found;
    }
}
