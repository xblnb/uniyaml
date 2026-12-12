package com.uniyaml.mixin;

import java.util.LinkedHashMap;
import java.util.Map;

import com.uniyaml.runtime.EventRuntime;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Fabric has no explosion callback; the fullest vanilla overload is wrapped. */
@Mixin(Level.class)
public abstract class LevelExplosionMixin {

    @Inject(method = "explode(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/damagesource/DamageSource;"
            + "Lnet/minecraft/world/level/ExplosionDamageCalculator;DDDFZLnet/minecraft/world/level/Level$ExplosionInteraction;)"
            + "Lnet/minecraft/world/level/Explosion;", at = @At("HEAD"))
    private void uniyaml$explosion(Entity source, DamageSource damage, ExplosionDamageCalculator calculator,
                                   double x, double y, double z, float radius, boolean fire,
                                   Level.ExplosionInteraction interaction,
                                   CallbackInfoReturnable<Explosion> cir) {
        Level level = (Level) (Object) this;
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("level.dimension", serverLevel.dimension().location().toString());
        values.put("x", x);
        values.put("y", y);
        values.put("z", z);
        EventRuntime.dispatch("level.explosion", values, null, null);
    }
}
