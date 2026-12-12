package com.uniyaml.core.content;

import com.uniyaml.core.SourceSpan;

/**
 * A patch for an existing block. Hardness, light emission and sound type are not data components,
 * so this is applied by the loader-specific {@code BlockStateBase} mixins at read time.
 */
public record BlockPatch(String id, Float hardness, Integer light, String sound, SourceSpan span) {

    public boolean isEmpty() {
        return hardness == null && light == null && sound == null;
    }
}
