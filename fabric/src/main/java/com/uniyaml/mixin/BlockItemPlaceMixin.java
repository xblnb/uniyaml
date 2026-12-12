package com.uniyaml.mixin;

import java.util.LinkedHashMap;
import java.util.Map;

import com.uniyaml.runtime.EventRuntime;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Fabric has no block-place callback; fires after a successful vanilla placement. */
@Mixin(BlockItem.class)
public abstract class BlockItemPlaceMixin {

    @Inject(method = "place", at = @At("TAIL"))
    private void uniyaml$placed(BlockPlaceContext context,
                                CallbackInfoReturnable<InteractionResult> cir) {
        InteractionResult result = cir.getReturnValue();
        if (result == null || !result.consumesAction()) {
            return;
        }
        if (context.getLevel().isClientSide() || !(context.getPlayer() instanceof ServerPlayer player)) {
            return;
        }
        BlockState state = context.getLevel().getBlockState(context.getClickedPos());
        Map<String, Object> values = new LinkedHashMap<>(
                com.uniyaml.fabric.UniYamlFabric.playerValues(player));
        values.put("block.id", BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString());
        values.put("block.x", (double) context.getClickedPos().getX());
        values.put("block.y", (double) context.getClickedPos().getY());
        values.put("block.z", (double) context.getClickedPos().getZ());
        EventRuntime.dispatch("block.placed", values, player, null);
    }
}
