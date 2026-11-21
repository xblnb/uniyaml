package com.uniyaml.neoforge;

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
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.AxeItem;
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
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

/**
 * NeoForge 适配层。
 *
 * <p>这里只做三件加载器相关的事：配置目录、当前服务端、物品/方块注册。
 * 其余逻辑（脚本编译、数据包、命令、重载）全部在共享代码里。</p>
 */
public final class NeoForgePlatform implements Platform {

    private IEventBus modBus;

    /** 模组构造期调用：读取启动期内容并注册。 */
    public void init(IEventBus modEventBus) {
        this.modBus = modEventBus;
        // 数据包语法按真实游戏版本走（1.20.1 复数目录 + item 字段，1.21.1 单数 + id）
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
    }

    @Override
    public Path configDir() {
        return FMLPaths.CONFIGDIR.get();
    }

    @Override
    public MinecraftServer currentServer() {
        return ServerLifecycleHooks.getCurrentServer();
    }

    @Override
    public void registerContent(List<ItemDef> items, List<BlockDef> blocks) {
        DeferredRegister.Items itemRegistry = DeferredRegister.createItems(UniYamlCommon.MOD_ID);
        DeferredRegister.Blocks blockRegistry = DeferredRegister.createBlocks(UniYamlCommon.MOD_ID);

        int itemCount = 0;
        int blockCount = 0;

        for (ItemDef def : items) {
            String path = localPath(def.id());
            if (path == null) {
                UniYamlCommon.LOGGER.warn("UniYAML: 跳过非本模组命名空间的物品 {}", def.id());
                continue;
            }
            itemRegistry.register(path, () -> createItem(def));
            UniYamlCommon.LOGGER.info("UniYAML: 注册物品 {}（{}）", def.id(), def.summary());
            itemCount++;
        }

        for (BlockDef def : blocks) {
            String path = localPath(def.id());
            if (path == null) {
                UniYamlCommon.LOGGER.warn("UniYAML: 跳过非本模组命名空间的方块 {}", def.id());
                continue;
            }
            DeferredBlock<Block> block = blockRegistry.register(path,
                    () -> com.uniyaml.platform.BlockFactory.create(def, blockProperties(def)));
            itemRegistry.registerSimpleBlockItem(block);
            UniYamlCommon.LOGGER.info("UniYAML: 注册方块 {}（{}）", def.id(), def.summary());
            blockCount++;
        }

        itemRegistry.register(modBus);
        blockRegistry.register(modBus);

        UniYamlCommon.LOGGER.info("UniYAML: 启动期注册 {} 个物品、{} 个方块", itemCount, blockCount);
    }

    @Override
    public String loaderId() {
        return "neoforge";
    }

    @Override
    public String modSignature() {
        try {
            return net.neoforged.fml.ModList.get().getMods().stream()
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

    @Override
    public com.uniyaml.core.contract.Oracle recipeOracle(net.minecraft.core.RegistryAccess registries) {
        return new com.uniyaml.probe.RecipeCodecOracle(registries);
    }

    // NeoForge 有 Recipe.CONDITIONAL_CODEC，契约可以真机探测；Fabric 侧保持不支持
    @Override
    public boolean refreshContracts(net.minecraft.server.MinecraftServer server) {
        return com.uniyaml.probe.ContractProbeRunner.runIfConfigured(server);
    }

    @Override
    public void markContractsApplied() {
        com.uniyaml.probe.ContractProbeRunner.markApplied();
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
            properties.rarity(Rarity.valueOf(def.rarity().toUpperCase(Locale.ROOT)));
        }
        if (def.durability() != null) {
            properties.durability(def.durability());
        }
        com.uniyaml.platform.ItemFactory.food(properties, def.food());

        if (def.tool() == null) {
            return new Item(properties);
        }

        Tier tier = tier(def.tier());
        // 构造器签名两版不同（1.20.1 还要显式伤害/攻速），交给版本适配层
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
