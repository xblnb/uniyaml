package com.uniyaml.platform;

import java.nio.file.Path;
import java.util.List;

import com.uniyaml.core.content.BlockDef;
import com.uniyaml.core.content.ItemDef;
import net.minecraft.server.MinecraftServer;

/**
 * 加载器差异的唯一收口点。
 *
 * <p>core 与大部分 Minecraft 代码都是加载器无关的（Brigadier、{@code PackResources}、
 * 命令、资源重载监听器在三家都一样），真正不同的只有五件事：</p>
 *
 * <ol>
 *   <li>入口怎么被调用（{@code @Mod} / {@code ModInitializer} / {@code @Mod}）；</li>
 *   <li>配置文件目录在哪；</li>
 *   <li>物品/方块怎么注册（{@code DeferredRegister} vs {@code Registry.register}）；</li>
 *   <li>资源包怎么注入（event vs {@code ResourceManagerHelper}）；</li>
 *   <li>命令/重载/服务端事件挂在哪个总线。</li>
 * </ol>
 *
 * <p>所以这个接口刻意做得很小：只包含"平台必须回答的问题"，其余逻辑保持共享。</p>
 */
public interface Platform {

    /** 配置目录，脚本目录是它下面的 {@code uniyaml/scripts}。 */
    Path configDir();

    /** 当前服务端；启动前/客户端侧可能为 null。 */
    MinecraftServer currentServer();

    /** 把 YAML 里声明的内容注册进游戏。各加载器实现不同。 */
    void registerContent(List<ItemDef> items, List<BlockDef> blocks);

    /**
     * 配方探测用 oracle；加载器不提供时返回 null（命令会明确提示不支持）。
     */
    /** 加载器标识，写进契约文件的 loader 字段。 */
    default String loaderId() {
        return "unknown";
    }

    /** 模组列表指纹：启动快照用它判断"模组变了，需要刷新"。 */
    default String modSignature() {
        return "";
    }

    default com.uniyaml.core.contract.Oracle recipeOracle(net.minecraft.core.RegistryAccess registries) {
        return null;
    }

    /**
     * 契约探测（{@code /uniyaml probe all}）。
     *
     * <p>只有能拿到真实 recipe codec 的加载器才支持——NeoForge / Forge 有
     * {@code Recipe.CONDITIONAL_CODEC}，Fabric 没有。默认不支持，由平台覆盖。</p>
     *
     * @return 是否真的重新生成了契约
     */
    default boolean refreshContracts(MinecraftServer server) {
        return false;
    }

    /** 契约刚被重新生成时重置"已应用"标记，避免首轮校验用旧结论。 */
    default void markContractsApplied() {
    }

    /**
     * 流体显示名。默认用"放置方块/桶"的名字；NeoForge 有 FluidType，能拿到真正的流体名。
     */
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
            // 名称解析失败不致命
        }
        return null;
    }
}
