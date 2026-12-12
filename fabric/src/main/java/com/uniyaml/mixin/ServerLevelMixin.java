package com.uniyaml.mixin;

import java.util.LinkedHashMap;
import java.util.Map;

import com.uniyaml.runtime.EventRuntime;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Fabric has no entity-join callback; the check sits on the server add path. */
@Mixin(ServerLevel.class)
public abstract class ServerLevelMixin {

    @Inject(method = "addFreshEntity", at = @At("HEAD"), cancellable = true)
    private void uniyaml$spawned(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        ServerLevel level = (ServerLevel) (Object) this;
        if (level.isClientSide()) {
            return;
        }
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("entity.type", BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString());
        values.put("entity.x", entity.getX());
        values.put("entity.y", entity.getY());
        values.put("entity.z", entity.getZ());
        boolean[] cancel = {false};
        EventRuntime.dispatch("entity.spawned", values, null, () -> cancel[0] = true);
        if (cancel[0]) {
            cir.setReturnValue(false);
        }
    }
}
