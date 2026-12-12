package com.uniyaml.mixin;

import java.util.LinkedHashMap;
import java.util.Map;

import com.uniyaml.runtime.EventRuntime;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Fabric has no container-close callback; {@code removed} is the vanilla close hook. */
@Mixin(AbstractContainerMenu.class)
public abstract class AbstractContainerMenuMixin {

    @Inject(method = "removed", at = @At("HEAD"))
    private void uniyaml$closed(Player player, CallbackInfo ci) {
        if (!(player instanceof ServerPlayer serverPlayer) || player.level().isClientSide()) {
            return;
        }
        AbstractContainerMenu self = (AbstractContainerMenu) (Object) this;
        Map<String, Object> values = new LinkedHashMap<>(
                com.uniyaml.fabric.UniYamlFabric.playerValues(serverPlayer));
        values.put("container.size", (double) self.slots.size());
        EventRuntime.dispatch("chest.closed", values, serverPlayer, null);
    }
}
