package com.uniyaml.platform;

import com.uniyaml.core.content.BlockDef;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.PressurePlateBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.BlockSetType;

/** Creates blocks with version-specific constructors. */
public final class BlockFactory {

    private BlockFactory() {
    }

    public static Block create(BlockDef def, BlockBehaviour.Properties properties) {
        String type = def.blockType() == null ? "basic" : def.blockType();
        return switch (type) {
            case "slab" -> new SlabBlock(properties);
            case "pressure_plate" -> new PressurePlateBlock(PressurePlateBlock.Sensitivity.EVERYTHING, properties, BlockSetType.STONE);
            case "stairs" -> new StairBlock(Blocks.STONE.defaultBlockState(), properties);
            case "fence" -> new FenceBlock(properties);
            case "wall" -> new WallBlock(properties);
            case "button" -> new ButtonBlock(properties, BlockSetType.STONE, 20, false);
            // 1.20.1 FallingBlock has no overridable codec().
            case "falling" -> new FallingBlock(properties);
            default -> new Block(properties);
        };
    }
}
