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

@EventBusSubscriber(modid = UniYamlCommon.MOD_ID)
public final class NeoForgeEventHooks {

    private NeoForgeEventHooks() {
    }

    @SubscribeEvent
    public static void onServerTick(net.neoforged.neoforge.event.tick.ServerTickEvent.Post event) {
        com.uniyaml.platform.TickWork.run(event.getServer());
    }

    @SubscribeEvent
    public static void onLevelTick(net.neoforged.neoforge.event.tick.LevelTickEvent.Post event) {
        if (event.getLevel().isClientSide()) {
            return;
        }
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("level.time", (double) event.getLevel().getGameTime());
        values.put("level.dimension", event.getLevel().dimension().location().toString());
        EventRuntime.dispatch("level.tick", values, null, null);
    }

    @SubscribeEvent
    public static void onServerStopping(net.neoforged.neoforge.event.server.ServerStoppingEvent event) {
        EventRuntime.dispatch("server.stopping", Map.of(), null, null);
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

    @SubscribeEvent
    public static void onLeftClickBlock(PlayerInteractEvent.LeftClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Map<String, Object> values = playerValues(player);
        values.put("block.id", BuiltInRegistries.BLOCK.getKey(
                event.getLevel().getBlockState(event.getPos()).getBlock()).toString());
        values.put("block.x", (double) event.getPos().getX());
        values.put("block.y", (double) event.getPos().getY());
        values.put("block.z", (double) event.getPos().getZ());
        EventRuntime.dispatch("block.left_clicked", values, player, () -> event.setCanceled(true));
    }

    @SubscribeEvent
    public static void onFarmlandTrample(
            net.neoforged.neoforge.event.level.BlockEvent.FarmlandTrampleEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Map<String, Object> values = playerValues(player);
        values.put("block.id", BuiltInRegistries.BLOCK.getKey(event.getState().getBlock()).toString());
        values.put("block.x", (double) event.getPos().getX());
        values.put("block.y", (double) event.getPos().getY());
        values.put("block.z", (double) event.getPos().getZ());
        EventRuntime.dispatch("block.farmland_trampled", values, player,
                () -> event.setCanceled(true));
    }

    @SubscribeEvent
    public static void onItemCrafted(PlayerEvent.ItemCraftedEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Map<String, Object> values = playerValues(player);
        values.put("item.id", BuiltInRegistries.ITEM.getKey(event.getCrafting().getItem()).toString());
        values.put("count", (double) event.getCrafting().getCount());
        EventRuntime.dispatch("item.crafted", values, player, null);
    }

    @SubscribeEvent
    public static void onItemSmelted(PlayerEvent.ItemSmeltedEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Map<String, Object> values = playerValues(player);
        values.put("item.id", BuiltInRegistries.ITEM.getKey(event.getSmelting().getItem()).toString());
        values.put("count", (double) event.getSmelting().getCount());
        EventRuntime.dispatch("item.smelted", values, player, null);
    }

    @SubscribeEvent
    public static void onAnyDeath(LivingDeathEvent event) {
        LivingEntity entity = event.getEntity();
        Map<String, Object> values = entityValues(entity);
        ServerPlayer player = entity instanceof ServerPlayer serverPlayer ? serverPlayer : null;
        EventRuntime.dispatch("entity.death", values, player, null);
    }

    @SubscribeEvent
    public static void onEntityJoin(net.neoforged.neoforge.event.entity.EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) {
            return;
        }
        EventRuntime.dispatch("entity.spawned", entityValues(event.getEntity()), null,
                () -> event.setCanceled(true));
    }

    @SubscribeEvent
    public static void onAdvancement(
            net.neoforged.neoforge.event.entity.player.AdvancementEvent.AdvancementEarnEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Map<String, Object> values = playerValues(player);
        values.put("advancement.id", event.getAdvancement().id().toString());
        EventRuntime.dispatch("player.advancement", values, player, null);
    }

    @SubscribeEvent
    public static void onContainerOpen(
            net.neoforged.neoforge.event.entity.player.PlayerContainerEvent.Open event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Map<String, Object> values = playerValues(player);
        values.put("container.size", (double) event.getContainer().slots.size());
        EventRuntime.dispatch("chest.opened", values, player, null);
    }

    @SubscribeEvent
    public static void onContainerClose(
            net.neoforged.neoforge.event.entity.player.PlayerContainerEvent.Close event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Map<String, Object> values = playerValues(player);
        values.put("container.size", (double) event.getContainer().slots.size());
        EventRuntime.dispatch("chest.closed", values, player, null);
    }

    @SubscribeEvent
    public static void onLevelLoad(net.neoforged.neoforge.event.level.LevelEvent.Load event) {
        if (!(event.getLevel() instanceof net.minecraft.server.level.ServerLevel level)) {
            return;
        }
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("level.dimension", level.dimension().location().toString());
        EventRuntime.dispatch("level.loaded", values, null, null);
    }

    @SubscribeEvent
    public static void onLevelUnload(net.neoforged.neoforge.event.level.LevelEvent.Unload event) {
        if (!(event.getLevel() instanceof net.minecraft.server.level.ServerLevel level)) {
            return;
        }
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("level.dimension", level.dimension().location().toString());
        EventRuntime.dispatch("level.unloaded", values, null, null);
    }

    @SubscribeEvent
    public static void onDimensionChanged(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Map<String, Object> values = playerValues(player);
        values.put("from", event.getFrom().location().toString());
        values.put("to", event.getTo().location().toString());
        EventRuntime.dispatch("player.dimension_changed", values, player, null);
    }

    @SubscribeEvent
    public static void onItemPickup(
            net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent.Pre event) {
        if (!(event.getPlayer() instanceof ServerPlayer player)) {
            return;
        }
        Map<String, Object> values = playerValues(player);
        var stack = event.getItemEntity().getItem();
        values.put("item.id", BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
        values.put("count", (double) stack.getCount());
        EventRuntime.dispatch("item.picked_up", values, player, () -> event.setCanPickup(
                net.neoforged.neoforge.common.util.TriState.FALSE));
    }

    @SubscribeEvent
    public static void onItemToss(net.neoforged.neoforge.event.entity.item.ItemTossEvent event) {
        if (!(event.getPlayer() instanceof ServerPlayer player)) {
            return;
        }
        Map<String, Object> values = playerValues(player);
        var stack = event.getEntity().getItem();
        values.put("item.id", BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
        values.put("count", (double) stack.getCount());
        EventRuntime.dispatch("item.dropped", values, player, () -> event.setCanceled(true));
    }

    @SubscribeEvent
    public static void onExplosion(net.neoforged.neoforge.event.level.ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof net.minecraft.server.level.ServerLevel level)) {
            return;
        }
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("level.dimension", level.dimension().location().toString());
        net.minecraft.world.phys.Vec3 center = event.getExplosion().center();
        values.put("x", center.x());
        values.put("y", center.y());
        values.put("z", center.z());
        EventRuntime.dispatch("level.explosion", values, null, null);
    }

    @SubscribeEvent
    public static void onPlayerTickTick(net.neoforged.neoforge.event.tick.PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        EventRuntime.dispatch("player.tick", playerValues(player), player, null);
    }

    @SubscribeEvent
    public static void onSleep(net.neoforged.neoforge.event.entity.player.CanPlayerSleepEvent event) {
        ServerPlayer player = event.getEntity();
        Map<String, Object> values = playerValues(player);
        values.put("block.x", (double) event.getPos().getX());
        values.put("block.y", (double) event.getPos().getY());
        values.put("block.z", (double) event.getPos().getZ());
        EventRuntime.dispatch("player.sleep", values, player, null);
    }

    private static Map<String, Object> entityValues(net.minecraft.world.entity.Entity entity) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("entity.type", BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString());
        values.put("entity.x", entity.getX());
        values.put("entity.y", entity.getY());
        values.put("entity.z", entity.getZ());
        return values;
    }

    private static Map<String, Object> playerValues(ServerPlayer player) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("player.name", player.getGameProfile().getName());
        values.put("player.health", (double) player.getHealth());
        values.put("player.level", (double) player.experienceLevel);
        return values;
    }
}
