package com.uniyaml.mixin;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.OptionalInt;

import com.uniyaml.runtime.EventRuntime;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Fabric has no container-open callback; the server open path is wrapped.
 *
 * <p>1.21.1 only ships {@code openMenu(MenuProvider)} on ServerPlayer (the two-argument overload
 * belongs to NeoForge's patched class), so the injector targets the single-argument entry point.</p>
 */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerOpenMenuMixin {

    @Inject(method = "openMenu(Lnet/minecraft/world/MenuProvider;)Ljava/util/OptionalInt;",
            at = @At("TAIL"))
    private void uniyaml$opened(MenuProvider provider,
                                CallbackInfoReturnable<OptionalInt> cir) {
        if (cir.getReturnValue() == null || cir.getReturnValue().isEmpty()) {
            return;
        }
        ServerPlayer self = (ServerPlayer) (Object) this;
        Map<String, Object> values = new LinkedHashMap<>(
                com.uniyaml.fabric.UniYamlFabric.playerValues(self));
        values.put("container.size", (double) self.containerMenu.slots.size());
        EventRuntime.dispatch("chest.opened", values, self, null);
    }
}
