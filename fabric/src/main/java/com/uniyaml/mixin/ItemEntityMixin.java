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
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Fabric has no item-pickup callback; fires when an item entity touches a player. */
@Mixin(ItemEntity.class)
public abstract class ItemEntityMixin {

    @Inject(method = "playerTouch", at = @At("HEAD"))
    private void uniyaml$pickedUp(Player player, CallbackInfo ci) {
        if (!(player instanceof ServerPlayer serverPlayer) || player.level().isClientSide()) {
            return;
        }
        ItemEntity self = (ItemEntity) (Object) this;
        if (self.isRemoved()) {
            return;
        }
        ItemStack stack = self.getItem();
        if (stack.isEmpty()) {
            return;
        }
        Map<String, Object> values = new LinkedHashMap<>(com.uniyaml.fabric.UniYamlFabric
                .playerValues(serverPlayer));
        values.put("item.id", BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
        values.put("count", (double) stack.getCount());
        EventRuntime.dispatch("item.picked_up", values, serverPlayer, null);
    }
}
