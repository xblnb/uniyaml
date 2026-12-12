package com.uniyaml.core.content;

import com.uniyaml.core.SourceSpan;

/**
 * A patch for an existing item, applied through data components at startup.
 *
 * <p>Only fields that are components in 1.21 are here: stack size, durability, rarity, fire
 * resistance, glint and food. Tool speed and block hardness are code-level properties, so they
 * are deliberately absent - a patch that cannot be applied would be a lie.
 */
public record ItemPatch(String id, boolean tag, Integer maxStackSize, Integer maxDamage,
                        String rarity, Boolean fireResistant, Boolean glint,
                        Food food, SourceSpan span) {

    /** {@code food:} block of a patch. */
    public record Food(int nutrition, float saturation, boolean alwaysEdible, boolean fastToEat) {
    }

    public boolean isEmpty() {
        return maxStackSize == null && maxDamage == null && rarity == null
                && fireResistant == null && glint == null && food == null;
    }
}
