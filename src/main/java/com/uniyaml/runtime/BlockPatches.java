package com.uniyaml.runtime;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.uniyaml.UniYamlCommon;
import com.uniyaml.core.content.BlockPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;

/**
 * The runtime side of {@code blocks_patch:}: a block -> patch map consulted by the loader mixins.
 *
 * <p>Nothing here touches the block instance, so no re-registration happens; the getters that
 * gameplay reads (destroy speed, light, sound) are intercepted in the mixin instead.
 */
public final class BlockPatches {

    private static final Map<Block, BlockPatch> PATCHES = new HashMap<>();

    private BlockPatches() {
    }

    public static void apply(List<BlockPatch> patches) {
        PATCHES.clear();
        int applied = 0;
        for (BlockPatch patch : patches) {
            ResourceLocation id = ResourceLocation.tryParse(patch.id());
            if (id == null) {
                continue;
            }
            if (!BuiltInRegistries.BLOCK.containsKey(id)) {
                UniYamlCommon.LOGGER.warn("UniYAML: blocks_patch 找不到方块 {}", patch.id());
                continue;
            }
            Block block = BuiltInRegistries.BLOCK.get(id);
            PATCHES.put(block, patch);
            applied++;
        }
        if (applied > 0) {
            UniYamlCommon.LOGGER.info("UniYAML: 应用 {} 条方块补丁", applied);
        }
    }

    public static BlockPatch of(Block block) {
        return PATCHES.get(block);
    }

    /** Resolves a sound name such as {@code stone} or {@code glass} to a {@link SoundType}. */
    public static SoundType sound(String name) {
        for (var field : SoundType.class.getFields()) {
            if (field.getName().equalsIgnoreCase(name) && field.getType() == SoundType.class) {
                try {
                    return (SoundType) field.get(null);
                } catch (IllegalAccessException ignored) {
                    return null;
                }
            }
        }
        return null;
    }
}
