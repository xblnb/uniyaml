package com.uniyaml.forge;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

import com.uniyaml.UniYamlCommon;
import com.uniyaml.core.content.BlockDef;
import com.uniyaml.core.content.ContentBootstrap;
import com.uniyaml.core.content.ItemDef;
import com.uniyaml.platform.CommonHooks;
import com.uniyaml.platform.Platform;
import com.uniyaml.script.StartupContent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Tier;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import net.minecraftforge.server.ServerLifecycleHooks;

/** Forge platform bindings. */
public final class ForgePlatform implements Platform {

    private static DeferredRegister<Item> items;
    private static DeferredRegister<net.minecraft.world.item.CreativeModeTab> tabs;

    public void init(IEventBus modBus) {
        CommonHooks.detectTargetVersion();

        ContentBootstrap.Content content =
                ContentBootstrap.load(configDir().resolve("uniyaml/scripts"));
        StartupContent.set(content);

        for (var diagnostic : content.diagnostics()) {
            if (diagnostic.isError()) {
                UniYamlCommon.LOGGER.error("UniYAML 启动期脚本错误: {} {}",
                        diagnostic.code(), diagnostic.message());
            }
        }

        registerContent(List.copyOf(content.items().values()), List.copyOf(content.blocks().values()));

        // blocks_patch: the getter intercepts in the mixin read this map.
        com.uniyaml.runtime.BlockPatches.apply(com.uniyaml.platform.BlockPatchBootstrap.load(
                configDir().resolve("uniyaml/scripts")));
        items.register(modBus);
        blocks.register(modBus);
        if (tabs != null) {
            tabs.register(modBus);
        }
        // Pack injection is registered on the MOD bus.
        modBus.addListener(ForgePacks::onAddPackFinders);
        modBus.addListener(ForgeEntityAttributes::apply);
    }

    private static final DeferredRegister<Block> blocks =
            DeferredRegister.create(ForgeRegistries.BLOCKS, UniYamlCommon.MOD_ID);

    @Override
    public Path configDir() {
        return FMLPaths.CONFIGDIR.get();
    }

    @Override
    public MinecraftServer currentServer() {
        return ServerLifecycleHooks.getCurrentServer();
    }

    @Override
    public void registerContent(List<ItemDef> itemDefs, List<BlockDef> blockDefs) {
        items = DeferredRegister.create(ForgeRegistries.ITEMS, UniYamlCommon.MOD_ID);
        tabs = DeferredRegister.create(net.minecraft.core.registries.Registries.CREATIVE_MODE_TAB,
                UniYamlCommon.MOD_ID);
        java.util.List<RegistryObject<Item>> tabItems = new java.util.ArrayList<>();

        int itemCount = 0;
        int blockCount = 0;

        for (ItemDef def : itemDefs) {
            String path = localPath(def.id());
            if (path == null) {
                UniYamlCommon.LOGGER.warn("UniYAML: 跳过非本模组命名空间的物品 {}", def.id());
                continue;
            }
            tabItems.add(items.register(path, () -> createItem(def)));
            UniYamlCommon.LOGGER.info("UniYAML: 注册物品 {}（{}）", def.id(), def.summary());
            itemCount++;
        }

        for (BlockDef def : blockDefs) {
            String path = localPath(def.id());
            if (path == null) {
                UniYamlCommon.LOGGER.warn("UniYAML: 跳过非本模组命名空间的方块 {}", def.id());
                continue;
            }
            RegistryObject<Block> block = blocks.register(path,
                    () -> com.uniyaml.platform.BlockFactory.create(def, blockProperties(def)));
            tabItems.add(items.register(path,
                    () -> new BlockItem(block.get(), new Item.Properties())));
            UniYamlCommon.LOGGER.info("UniYAML: 注册方块 {}（{}）", def.id(), def.summary());
            blockCount++;
        }

        // Registered content is otherwise invisible: vanilla never puts it in a tab.
        tabs.register("main", () -> net.minecraft.world.item.CreativeModeTab.builder()
                .title(net.minecraft.network.chat.Component.literal("UniYAML"))
                .icon(() -> new net.minecraft.world.item.ItemStack(tabItems.isEmpty()
                        ? net.minecraft.world.item.Items.BARRIER : tabItems.get(0).get()))
                .displayItems((params, output) ->
                        tabItems.forEach(item -> output.accept(item.get())))
                .build());

        UniYamlCommon.LOGGER.info("UniYAML: 启动期注册 {} 个物品、{} 个方块", itemCount, blockCount);
    }

    @Override
    public String loaderId() {
        return "forge";
    }

    @Override
    public String modSignature() {
        try {
            return ModList.get().getMods().stream()
                    .map(mod -> mod.getModId() + "@" + mod.getVersion())
                    .sorted()
                    .reduce("", (a, b) -> a + "|" + b);
        } catch (Exception e) {
            return "";
        }
    }

    @Override
    public String fluidName(net.minecraft.world.level.material.Fluid fluid) {
        try {
            return fluid.getFluidType().getDescription().getString();
        } catch (Exception ignored) {
            return Platform.super.fluidName(fluid);
        }
    }

    private static String localPath(String id) {
        return id.startsWith(UniYamlCommon.MOD_ID + ":")
                ? id.substring(UniYamlCommon.MOD_ID.length() + 1)
                : null;
    }

    private static Item createItem(ItemDef def) {
        Item.Properties properties = new Item.Properties().stacksTo(def.effectiveStack());
        properties = com.uniyaml.platform.ItemFactory.decorate(properties, def);

        if (def.rarity() != null) {
            properties.rarity(net.minecraft.world.item.Rarity.valueOf(
                    def.rarity().toUpperCase(Locale.ROOT)));
        }
        if (def.durability() != null) {
            properties.durability(def.durability());
        }
        com.uniyaml.platform.ItemFactory.food(properties, def.food());

        if (def.tool() == null) {
            return new Item(properties);
        }
        Tier tier = tier(def.tier());
        Item tool = com.uniyaml.platform.ToolItems.create(def.tool(), tier, properties);
        return tool == null ? new Item(properties) : tool;
    }

    private static Tier tier(String name) {
        return switch (name) {
            case "wooden" -> Tiers.WOOD;
            case "stone" -> Tiers.STONE;
            case "iron" -> Tiers.IRON;
            case "gold" -> Tiers.GOLD;
            case "diamond" -> Tiers.DIAMOND;
            case "netherite" -> Tiers.NETHERITE;
            default -> Tiers.IRON;
        };
    }

    private static BlockBehaviour.Properties blockProperties(BlockDef def) {
        BlockBehaviour.Properties properties = BlockBehaviour.Properties.of()
                .strength(def.effectiveHardness(), def.effectiveResistance())
                .sound(soundType(def.sound()));
        if (def.light() != null) {
            properties.lightLevel(state -> def.light());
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
            case "glass" -> SoundType.GLASS;
            case "metal" -> SoundType.METAL;
            case "wool" -> SoundType.WOOL;
            case "glass2" -> SoundType.GLASS;
            default -> SoundType.STONE;
        };
    }
}
