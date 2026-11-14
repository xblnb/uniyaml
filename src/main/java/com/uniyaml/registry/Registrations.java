package com.uniyaml.registry;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.mojang.logging.LogUtils;
import com.uniyaml.UniYaml;
import com.uniyaml.core.Diagnostic;
import com.uniyaml.core.content.BlockDef;
import com.uniyaml.core.content.ContentBootstrap;
import com.uniyaml.core.content.ItemDef;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.slf4j.Logger;

/**
 * 把 YAML 里声明的物品/方块注册进游戏。
 *
 * <p>注册只能在模组构造期做，所以这里先做一次"启动期编译"，只取内容定义。
 * 只注册本模组命名空间（{@code uniyaml:}）下的 id——别的命名空间需要由对应模组自己注册。</p>
 */
public final class Registrations {

    private static final Logger LOGGER = LogUtils.getLogger();

    private static final String SCRIPTS = "uniyaml/scripts";

    private static ContentBootstrap.Content content =
            new ContentBootstrap.Content(Map.of(), Map.of(), List.of());

    private Registrations() {
    }

    public static void init(IEventBus modEventBus) {
        content = ContentBootstrap.load(FMLPaths.CONFIGDIR.get().resolve(SCRIPTS));

        for (Diagnostic diagnostic : content.diagnostics()) {
            if (diagnostic.isError()) {
                LOGGER.error("UniYAML 启动期脚本错误: {} {}", diagnostic.code(), diagnostic.message());
            }
        }

        DeferredRegister.Items items = DeferredRegister.createItems(UniYaml.MOD_ID);
        DeferredRegister.Blocks blocks = DeferredRegister.createBlocks(UniYaml.MOD_ID);

        int itemCount = 0;
        int blockCount = 0;

        for (ItemDef def : content.items().values()) {
            String path = ContentBootstrap.localPath(def.id(), UniYaml.MOD_ID);
            if (path == null) {
                LOGGER.warn("UniYAML: 跳过非本模组命名空间的物品 {}", def.id());
                continue;
            }
            items.register(path, () -> createItem(def));
            itemCount++;
        }

        for (BlockDef def : content.blocks().values()) {
            String path = ContentBootstrap.localPath(def.id(), UniYaml.MOD_ID);
            if (path == null) {
                LOGGER.warn("UniYAML: 跳过非本模组命名空间的方块 {}", def.id());
                continue;
            }
            DeferredBlock<Block> block = blocks.registerSimpleBlock(path, blockProperties());
            items.registerSimpleBlockItem(block);
            blockCount++;
        }

        items.register(modEventBus);
        blocks.register(modEventBus);

        LOGGER.info("UniYAML: 启动期注册 {} 个物品、{} 个方块", itemCount, blockCount);
    }

    /** 启动期的内容快照，用于在重载时提示"内容定义变了，要重启"。 */
    public static ContentBootstrap.Content startupContent() {
        return content;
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
