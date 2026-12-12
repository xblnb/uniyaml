package com.uniyaml.runtime;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import com.uniyaml.core.structure.BlockView;
import com.uniyaml.core.structure.CellSpec;
import com.uniyaml.core.structure.StructureDef;
import com.uniyaml.core.structure.StructureMatcher;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

/**
 * Binds the pure matcher to a real level: reads block ids, states and tags, and can place a
 * pattern for the {@code /uniyaml structure build} demo command.
 */
public final class StructureWorld implements StructureMatcher.World {

    private final ServerLevel level;

    public StructureWorld(ServerLevel level) {
        this.level = level;
    }

    @Override
    public BlockView block(int x, int y, int z) {
        return view(level.getBlockState(new BlockPos(x, y, z)));
    }

    @Override
    public Set<String> tags(int x, int y, int z) {
        BlockState state = level.getBlockState(new BlockPos(x, y, z));
        if (state.isAir()) {
            return Set.of();
        }
        Set<String> ids = new LinkedHashSet<>();
        state.getBlock().builtInRegistryHolder().tags()
                .forEach(tag -> ids.add(tag.location().toString()));
        return ids;
    }

    private static BlockView view(BlockState state) {
        if (state.isAir()) {
            return BlockView.AIR;
        }
        String id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
        Map<String, String> properties = new LinkedHashMap<>();
        for (Property<?> property : state.getProperties()) {
            properties.put(property.getName(), nameOf(state, property));
        }
        return BlockView.of(id, properties);
    }

    private static <T extends Comparable<T>> String nameOf(BlockState state, Property<T> property) {
        return property.getName(state.getValue(property));
    }

    /**
     * Places one rotation of a pattern around the controller position and returns how many blocks
     * were written. Air cells are cleared, {@code any} cells are left alone.
     */
    public int build(StructureDef def, StructureMatcher.Pos controller, int rotation,
                     boolean mirrored) {
        int written = 0;
        for (int y = 0; y < def.sizeY(); y++) {
            for (int z = 0; z < def.sizeZ(); z++) {
                for (int x = 0; x < def.sizeX(); x++) {
                    CellSpec cell = def.cell(x, y, z);
                    if (cell.kind() == CellSpec.Kind.ANY) {
                        continue;
                    }
                    StructureMatcher.Pos target = StructureMatcher.place(
                            def, controller, rotation, mirrored, x, y, z);
                    BlockPos pos = new BlockPos(target.x(), target.y(), target.z());
                    if (cell.kind() == CellSpec.Kind.AIR) {
                        level.setBlock(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
                        written++;
                        continue;
                    }
                    String id = cell.kind() == CellSpec.Kind.BLOCK ? cell.id() : firstOfTag(cell.id());
                    if (id == null) {
                        continue;
                    }
                    Block block = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id));
                    BlockState state = block.defaultBlockState();
                    for (Map.Entry<String, String> entry : cell.states().entrySet()) {
                        state = apply(state, entry.getKey(), entry.getValue());
                    }
                    level.setBlock(pos, state, 3);
                    written++;
                }
            }
        }
        return written;
    }

    private static String firstOfTag(String tagId) {
        var tag = net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.BLOCK,
                ResourceLocation.parse(tagId));
        return BuiltInRegistries.BLOCK.getTag(tag)
                .flatMap(holders -> holders.stream().findFirst())
                .map(holder -> BuiltInRegistries.BLOCK.getKey(holder.value()).toString())
                .orElse(null);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static BlockState apply(BlockState state, String name, String value) {
        for (Property property : state.getProperties()) {
            if (!property.getName().equals(name)) {
                continue;
            }
            java.util.Optional found = property.getValue(value);
            if (found.isPresent()) {
                return state.setValue(property, (Comparable) found.get());
            }
        }
        return state;
    }
}
