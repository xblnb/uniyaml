package com.uniyaml.mixin;

import java.util.LinkedHashMap;
import java.util.Map;

import com.uniyaml.runtime.EventRuntime;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Fabric has no advancement callback; fires when an advancement becomes done. */
@Mixin(PlayerAdvancements.class)
public abstract class PlayerAdvancementsMixin {

    @Shadow
    private ServerPlayer player;

    @Inject(method = "award", at = @At("TAIL"))
    private void uniyaml$awarded(AdvancementHolder holder, String criterion,
                                 CallbackInfoReturnable<Boolean> cir) {
        if (!Boolean.TRUE.equals(cir.getReturnValue()) || player == null
                || player.level().isClientSide()) {
            return;
        }
        Map<String, Object> values = new LinkedHashMap<>(
                com.uniyaml.fabric.UniYamlFabric.playerValues(player));
        values.put("advancement.id", holder.id().toString());
        EventRuntime.dispatch("player.advancement", values, player, null);
    }
}
