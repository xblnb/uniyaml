package com.uniyaml.mixin;

import java.util.LinkedHashMap;
import java.util.Map;

import com.uniyaml.runtime.EventRuntime;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Fabric has no item-toss callback; fires after the item entity was created. */
@Mixin(Player.class)
public abstract class PlayerDropMixin {

    @Inject(method = "drop(Lnet/minecraft/world/item/ItemStack;Z)Lnet/minecraft/world/entity/item/ItemEntity;",
            at = @At("TAIL"))
    private void uniyaml$dropped(ItemStack stack, boolean dropAround,
                                 CallbackInfoReturnable<ItemEntity> cir) {
        Player self = (Player) (Object) this;
        if (!(self instanceof ServerPlayer player) || player.level().isClientSide()) {
            return;
        }
        if (stack.isEmpty()) {
            return;
        }
        Map<String, Object> values = new LinkedHashMap<>(
                com.uniyaml.fabric.UniYamlFabric.playerValues(player));
        values.put("item.id", BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
        values.put("count", (double) stack.getCount());
        EventRuntime.dispatch("item.dropped", values, player, null);
    }
}
