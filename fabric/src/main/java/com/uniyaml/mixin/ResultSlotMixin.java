package com.uniyaml.mixin;

import java.util.LinkedHashMap;
import java.util.Map;

import com.uniyaml.runtime.EventRuntime;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Fabric has no craft callback: fires after the player takes a crafting result. */
@Mixin(ResultSlot.class)
public abstract class ResultSlotMixin {

    @Inject(method = "onTake", at = @At("TAIL"))
    private void uniyaml$crafted(Player player, ItemStack stack, CallbackInfo ci) {
        if (!(player instanceof ServerPlayer serverPlayer) || player.level().isClientSide()) {
            return;
        }
        Map<String, Object> values = new LinkedHashMap<>(com.uniyaml.fabric.UniYamlFabric
                .playerValues(serverPlayer));
        values.put("item.id", BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
        values.put("count", (double) stack.getCount());
        EventRuntime.dispatch("item.crafted", values, serverPlayer, null);
    }
}
