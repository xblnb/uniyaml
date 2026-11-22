package com.uniyaml.compat;

import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;

/** Mob effect lookup across 1.20.1 / 1.21.1 mappings. */
public final class Effects {

    private Effects() {
    }

    public static MobEffectInstance instance(Holder<MobEffect> effect, int duration, int amplifier) {
        return new MobEffectInstance(effect.value(), duration, amplifier);
    }
}