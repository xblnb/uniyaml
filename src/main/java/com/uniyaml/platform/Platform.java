package com.uniyaml.platform;

import java.nio.file.Path;
import java.util.List;

import com.uniyaml.core.content.BlockDef;
import com.uniyaml.core.content.ItemDef;
import net.minecraft.server.MinecraftServer;

/** Loader abstraction. */
public interface Platform {

    Path configDir();

    MinecraftServer currentServer();

    void registerContent(List<ItemDef> items, List<BlockDef> blocks);

    default String loaderId() {
        return "unknown";
    }

    default String modSignature() {
        return "";
    }

    default com.uniyaml.core.contract.Oracle recipeOracle(net.minecraft.core.RegistryAccess registries) {
        return null;
    }

    /**
     * Contract probing ({@code /uniyaml probe all}).
     *
     * <p>Only loaders with a real recipe codec support it: NeoForge/Forge have
     * {@code Recipe.CONDITIONAL_CODEC}, Fabric does not. Default is unsupported.</p>
     *
     * @return whether contracts were actually regenerated
     */
    default boolean refreshContracts(MinecraftServer server) {
        return false;
    }

    default void markContractsApplied() {
    }

    default String fluidName(net.minecraft.world.level.material.Fluid fluid) {
        try {
            var state = fluid.defaultFluidState().createLegacyBlock();
            if (!state.isAir()) {
                return new net.minecraft.world.item.ItemStack(state.getBlock())
                        .getHoverName().getString();
            }
            var bucket = fluid.getBucket();
            if (bucket != null) {
                return new net.minecraft.world.item.ItemStack(bucket).getHoverName().getString();
            }
        } catch (Exception ignored) {
        }
        return null;
    }
}
