package com.uniyaml.neoforge;

import java.util.LinkedHashMap;
import java.util.Map;

import com.uniyaml.UniYamlCommon;
import com.uniyaml.runtime.EventRuntime;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.ICancellableEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * 把真实游戏事件翻译成 {@code on:} 绑定的属性表，再交给 {@link EventRuntime}。
 *
 * <p>只处理服务端玩家相关事件——脚本的副作用（发消息、给物品、执行命令）
 * 都必须在服务端发生，客户端重复执行会造成双倍效果。</p>
 */
@EventBusSubscriber(modid = UniYamlCommon.MOD_ID)
public final class NeoForgeEventHooks {

    private NeoForgeEventHooks() {
    }

    /** 配方移除的代际检测 + 持久变量落盘（都是每 tick 一次的轻量检查）。 */
    @SubscribeEvent
    public static void onServerTick(net.neoforged.neoforge.event.tick.ServerTickEvent.Post event) {
        com.uniyaml.platform.RecipeDump.tick(event.getServer());   // 删除前快照：分析删除影响要用原始配方表
        com.uniyaml.script.RecipeRemover.onServerTick(event.getServer());
        com.uniyaml.runtime.VariableStore.flushIfDirty();
    }

    @SubscribeEvent
    public static void onServerStopping(net.neoforged.neoforge.event.server.ServerStoppingEvent event) {
        com.uniyaml.runtime.VariableStore.save();
    }

    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            EventRuntime.dispatch("player.logged_in", playerValues(player), player, null);
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            Map<String, Object> values = new LinkedHashMap<>();
            values.put("player.name", player.getGameProfile().getName());
            EventRuntime.dispatch("player.logged_out", values, player, null);
        }
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            Map<String, Object> values = playerValues(player);
            values.put("player.x", player.getX());
            EventRuntime.dispatch("player.death", values, player, () -> event.setCanceled(true));
        }
    }

    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }

        BlockState state = event.getLevel().getBlockState(event.getPos());
        Map<String, Object> values = playerValues(player);
        values.put("block.id", BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString());
        values.put("block.x", (double) event.getPos().getX());
        values.put("block.y", (double) event.getPos().getY());
        values.put("block.z", (double) event.getPos().getZ());

        EventRuntime.dispatch("block.right_clicked", values, player, () -> event.setCanceled(true));
    }

    @SubscribeEvent
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }

        Map<String, Object> values = playerValues(player);
        values.put("item.id", BuiltInRegistries.ITEM.getKey(event.getItemStack().getItem()).toString());

        EventRuntime.dispatch("item.right_clicked", values, player, () -> event.setCanceled(true));
    }

    @SubscribeEvent
    public static void onDamage(LivingDamageEvent.Pre event) {
        LivingEntity entity = event.getEntity();
        ServerPlayer player = entity instanceof ServerPlayer serverPlayer ? serverPlayer : null;

        Map<String, Object> values = new LinkedHashMap<>();
        values.put("entity.type", BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString());
        values.put("entity.health", (double) entity.getHealth());

        ICancellableEvent cancellable = event instanceof ICancellableEvent cancelable ? cancelable : null;
        EventRuntime.dispatch("entity.hurt", values, player, cancellable == null ? null : () -> cancellable.setCanceled(true));
    }

    @SubscribeEvent
    public static void onChat(net.neoforged.neoforge.event.ServerChatEvent event) {
        if (!(event.getPlayer() instanceof ServerPlayer player)) {
            return;
        }
        Map<String, Object> values = playerValues(player);
        values.put("message", event.getMessage().getString());
        EventRuntime.dispatch("player.chat", values, player, () -> event.setCanceled(true));
    }

    @SubscribeEvent
    public static void onBlockBreak(net.neoforged.neoforge.event.level.BlockEvent.BreakEvent event) {
        if (!(event.getPlayer() instanceof ServerPlayer player)) {
            return;
        }
        Map<String, Object> values = playerValues(player);
        values.put("block.id", BuiltInRegistries.BLOCK.getKey(event.getState().getBlock()).toString());
        values.put("block.x", (double) event.getPos().getX());
        values.put("block.y", (double) event.getPos().getY());
        values.put("block.z", (double) event.getPos().getZ());
        EventRuntime.dispatch("block.break", values, player, () -> event.setCanceled(true));
    }

    @SubscribeEvent
    public static void onBlockPlaced(net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Map<String, Object> values = playerValues(player);
        values.put("block.id", BuiltInRegistries.BLOCK.getKey(event.getPlacedBlock().getBlock()).toString());
        values.put("block.x", (double) event.getPos().getX());
        values.put("block.y", (double) event.getPos().getY());
        values.put("block.z", (double) event.getPos().getZ());
        EventRuntime.dispatch("block.placed", values, player, () -> event.setCanceled(true));
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            EventRuntime.dispatch("player.respawn", playerValues(player), player, null);
        }
    }

    private static Map<String, Object> playerValues(ServerPlayer player) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("player.name", player.getGameProfile().getName());
        values.put("player.health", (double) player.getHealth());
        values.put("player.level", (double) player.experienceLevel);
        return values;
    }
}
