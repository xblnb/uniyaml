package com.uniyaml.mixin;

import java.util.LinkedHashMap;
import java.util.Map;

import com.uniyaml.runtime.EventRuntime;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Fabric has no farmland-trample callback, so the vanilla method is wrapped. */
@Mixin(FarmBlock.class)
public abstract class FarmBlockMixin {

    @Inject(method = "turnToDirt", at = @At("HEAD"), cancellable = true)
    private static void uniyaml$trample(Entity entity, BlockState state, Level level, BlockPos pos,
                                        CallbackInfo ci) {
        if (!(entity instanceof ServerPlayer player) || level.isClientSide()) {
            return;
        }
        Map<String, Object> values = new LinkedHashMap<>(com.uniyaml.fabric.UniYamlFabric
                .playerValues(player));
        values.put("block.id", BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString());
        values.put("block.x", (double) pos.getX());
        values.put("block.y", (double) pos.getY());
        values.put("block.z", (double) pos.getZ());
        boolean[] cancel = {false};
        EventRuntime.dispatch("block.farmland_trampled", values, player, () -> cancel[0] = true);
        if (cancel[0]) {
            ci.cancel();
        }
    }
}
