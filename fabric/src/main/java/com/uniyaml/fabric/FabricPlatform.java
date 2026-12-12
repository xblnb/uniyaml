package com.uniyaml.fabric;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

import com.uniyaml.core.content.BlockDef;
import com.uniyaml.core.content.ItemDef;
import com.uniyaml.platform.Platform;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.HoeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.PickaxeItem;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.ShovelItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tier;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;

/** Fabric platform bindings. */
public final class FabricPlatform implements Platform {

    private volatile MinecraftServer server;

    void server(MinecraftServer server) {
        this.server = server;
    }

    @Override
    public Path configDir() {
        return FabricLoader.getInstance().getConfigDir();
    }

    @Override
    public MinecraftServer currentServer() {
        return server;
    }

    @Override
    public String loaderId() {
        return "fabric";
    }

    @Override
    public String modSignature() {
        try {
            return net.fabricmc.loader.api.FabricLoader.getInstance().getAllMods().stream()
                    .map(mod -> mod.getMetadata().getId() + "@"
                            + mod.getMetadata().getVersion().getFriendlyString())
                    .sorted()
                    .reduce("", (a, b) -> a + "|" + b);
        } catch (Exception e) {
            return "";
        }
    }

    @Override
    public void registerContent(List<ItemDef> items, List<BlockDef> blocks) {
        int itemCount = 0;
        int blockCount = 0;
        java.util.List<net.minecraft.world.item.Item> tabItems =
                new java.util.ArrayList<>();

        for (ItemDef def : items) {
            ResourceLocation id = com.uniyaml.compat.Ids.parse(def.id());
            if (!id.getNamespace().equals(UniYamlFabric.MOD_ID)) {
                continue;
            }
            net.minecraft.world.item.Item registered = createItem(def);
            Registry.register(BuiltInRegistries.ITEM, id, registered);
            tabItems.add(registered);
            UniYamlFabric.LOGGER.info("UniYAML: 注册物品 {}（{}）", def.id(), def.summary());
            itemCount++;
        }

        for (BlockDef def : blocks) {
            ResourceLocation id = com.uniyaml.compat.Ids.parse(def.id());
            if (!id.getNamespace().equals(UniYamlFabric.MOD_ID)) {
                continue;
            }
            Block block = Registry.register(BuiltInRegistries.BLOCK, id,
                    com.uniyaml.platform.BlockFactory.create(def, blockProperties(def)));
            net.minecraft.world.item.Item blockItem =
                    Registry.register(BuiltInRegistries.ITEM, id,
                            new BlockItem(block, new Item.Properties()));
            tabItems.add(blockItem);
            UniYamlFabric.LOGGER.info("UniYAML: 注册方块 {}（{}）", def.id(), def.summary());
            blockCount++;
        }

        // Registered content is otherwise invisible: vanilla never puts it in a tab.
        Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB,
                com.uniyaml.compat.Ids.parse(UniYamlFabric.MOD_ID + ":main"),
                net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup.builder()
                        .title(net.minecraft.network.chat.Component.literal("UniYAML"))
                        .icon(() -> new net.minecraft.world.item.ItemStack(tabItems.isEmpty()
                                ? net.minecraft.world.item.Items.BARRIER : tabItems.get(0)))
                        .displayItems((params, output) -> tabItems.forEach(output::accept))
                        .build());

        UniYamlFabric.LOGGER.info("UniYAML: 启动期注册 {} 个物品、{} 个方块", itemCount, blockCount);
    }

    private static Item createItem(ItemDef def) {
        Item.Properties properties = new Item.Properties().stacksTo(def.effectiveStack());
        properties = com.uniyaml.platform.ItemFactory.decorate(properties, def);

        if (def.rarity() != null) {
            properties.rarity(Rarity.valueOf(def.rarity().toUpperCase(Locale.ROOT)));
        }
        if (def.durability() != null) {
            properties.durability(def.durability());
        }
        com.uniyaml.platform.ItemFactory.food(properties, def.food());

        if (def.tool() == null) {
            return new Item(properties);
        }

        Tier tier = switch (def.tier()) {
            case "wooden" -> Tiers.WOOD;
            case "stone" -> Tiers.STONE;
            case "iron" -> Tiers.IRON;
            case "gold" -> Tiers.GOLD;
            case "diamond" -> Tiers.DIAMOND;
            case "netherite" -> Tiers.NETHERITE;
            default -> Tiers.IRON;
        };

        // Constructor signatures differ (1.20.1 needs explicit damage/speed); delegated to compat.
        Item tool = com.uniyaml.platform.ToolItems.create(def.tool(), tier, properties);
        return tool == null ? new Item(properties) : tool;
    }

    private static BlockBehaviour.Properties blockProperties(BlockDef def) {
        BlockBehaviour.Properties properties = BlockBehaviour.Properties.of()
                .strength(def.effectiveHardness(), def.effectiveResistance())
                .sound(soundType(def.sound()));

        if (def.light() != null && def.light() > 0) {
            int light = def.light();
            properties.lightLevel(state -> light);
        }
        if (Boolean.TRUE.equals(def.requiresTool())) {
            properties.requiresCorrectToolForDrops();
        }
        return properties;
    }

    private static SoundType soundType(String name) {
        if (name == null) {
            return SoundType.STONE;
        }
        return switch (name) {
            case "wood" -> SoundType.WOOD;
            case "gravel" -> SoundType.GRAVEL;
            case "grass" -> SoundType.GRASS;
            case "sand" -> SoundType.SAND;
            case "wool" -> SoundType.WOOL;
            case "glass" -> SoundType.GLASS;
            case "metal" -> SoundType.METAL;
            case "plant" -> SoundType.CROP;
            case "snow" -> SoundType.SNOW;
            case "ladder" -> SoundType.LADDER;
            case "bamboo" -> SoundType.BAMBOO;
            case "deepslate" -> SoundType.DEEPSLATE;
            case "netherite_block" -> SoundType.NETHERITE_BLOCK;
            case "mud" -> SoundType.MUD;
            default -> SoundType.STONE;
        };
    }
}
