package com.uniyaml.platform;

import com.uniyaml.core.content.BlockDef;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.PressurePlateBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.BlockSetType;

/**
 * 复合方块类型的实例化：数据面只声明 `block_type`，这里选择正确的 Block 子类。
 *
 * <p>没有实现的类型（stairs/fence/wall/button）在解析阶段就会报 UY060，
 * 不会走到这里退化成普通方块。</p>
 */
public final class BlockFactory {

    private BlockFactory() {
    }

    public static Block create(BlockDef def, BlockBehaviour.Properties properties) {
        String type = def.blockType() == null ? "basic" : def.blockType();
        return switch (type) {
            case "slab" -> new SlabBlock(properties);
            case "pressure_plate" -> new PressurePlateBlock(BlockSetType.STONE, properties);
            case "falling" -> new FallingBlock(properties) {
                @Override
                protected com.mojang.serialization.MapCodec<? extends FallingBlock> codec() {
                    return com.mojang.serialization.MapCodec.unit(this);
                }
            };
            default -> new Block(properties);
        };
    }
}
