package com.uniyaml.neoforge;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

import com.uniyaml.UniYamlCommon;
import com.uniyaml.core.content.BlockDef;
import com.uniyaml.core.content.ContentBootstrap;
import com.uniyaml.core.content.ItemDef;
import com.uniyaml.script.StartupContent;
import com.uniyaml.platform.Platform;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Block;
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
            itemCount++;
        }

        for (BlockDef def : blocks) {
            String path = localPath(def.id());
            if (path == null) {
                UniYamlCommon.LOGGER.warn("UniYAML: 跳过非本模组命名空间的方块 {}", def.id());
                continue;
            }
            DeferredBlock<Block> block = blockRegistry.registerSimpleBlock(path, blockProperties());
            itemRegistry.registerSimpleBlockItem(block);
            blockCount++;
        }

        itemRegistry.register(modBus);
        blockRegistry.register(modBus);

        UniYamlCommon.LOGGER.info("UniYAML: 启动期注册 {} 个物品、{} 个方块", itemCount, blockCount);
    }

    private static String localPath(String id) {
        return id.startsWith(UniYamlCommon.MOD_ID + ":")
                ? id.substring(UniYamlCommon.MOD_ID.length() + 1)
                : null;
    }

    private static Item createItem(ItemDef def) {
        Item.Properties properties = new Item.Properties();
        if (def.stack() != null) {
            properties.stacksTo(def.stack());
        }
        if (def.rarity() != null) {
            properties.rarity(Rarity.valueOf(def.rarity().toUpperCase(Locale.ROOT)));
        }
        return new Item(properties);
    }

    private static BlockBehaviour.Properties blockProperties() {
        return BlockBehaviour.Properties.of().strength(2.0f);
    }
}
