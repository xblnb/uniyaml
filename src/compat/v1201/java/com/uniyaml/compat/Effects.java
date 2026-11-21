package com.uniyaml.compat;

import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;

/** 状态效果实例：1.21 收 Holder，1.20.1 收 MobEffect 本体。 */
public final class Effects {

    private Effects() {
    }

    public static MobEffectInstance instance(Holder<MobEffect> effect, int duration, int amplifier) {
        return new MobEffectInstance(effect.value(), duration, amplifier);
    }
}