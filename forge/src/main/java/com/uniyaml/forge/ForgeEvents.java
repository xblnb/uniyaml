package com.uniyaml.forge;

import java.util.LinkedHashMap;
import java.util.Map;

import com.uniyaml.UniYamlCommon;
import com.uniyaml.platform.CommonHooks;
import com.uniyaml.runtime.EventRuntime;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.ServerChatEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = UniYamlCommon.MOD_ID)
public final class ForgeEvents {

    private ForgeEvents() {
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        CommonHooks.registerCommands(event.getDispatcher());
    }

    @SubscribeEvent
    public static void onAddReloadListener(AddReloadListenerEvent event) {
        event.addListener(CommonHooks.reloadListener());
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        CommonHooks.onServerStarted(event.getServer());
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server == null) {
            return;
        }
        com.uniyaml.platform.TickWork.run(server);
    }

    // ---------------------------------------------------------------- events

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
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            EventRuntime.dispatch("player.respawn", playerValues(player), player, null);
        }
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            Map<String, Object> values = playerValues(player);
            values.put("player.x", player.getX());
            EventRuntime.dispatch("player.death", values, player, cancelOf(event));
        }
    }

    @SubscribeEvent
    public static void onHurt(LivingHurtEvent event) {
        LivingEntity entity = event.getEntity();
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("entity.type", BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString());
        values.put("entity.health", (double) entity.getHealth());
        ServerPlayer player = entity instanceof ServerPlayer serverPlayer ? serverPlayer : null;
        EventRuntime.dispatch("entity.hurt", values, player, cancelOf(event));
    }

    @SubscribeEvent
    public static void onChat(ServerChatEvent event) {
        if (!(event.getPlayer() instanceof ServerPlayer player)) {
            return;
        }
        Map<String, Object> values = playerValues(player);
        values.put("message", event.getMessage().getString());
        EventRuntime.dispatch("player.chat", values, player, cancelOf(event));
    }

    @SubscribeEvent
    public static void onBlockBreak(BlockEvent.BreakEvent event) {
        if (!(event.getPlayer() instanceof ServerPlayer player)) {
            return;
        }
        Map<String, Object> values = playerValues(player);
        blockValues(values, event.getState(), event.getPos());
        EventRuntime.dispatch("block.break", values, player, cancelOf(event));
    }

    @SubscribeEvent
    public static void onBlockPlaced(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Map<String, Object> values = playerValues(player);
        blockValues(values, event.getPlacedBlock(), event.getPos());
        EventRuntime.dispatch("block.placed", values, player, cancelOf(event));
    }

    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Map<String, Object> values = playerValues(player);
        blockValues(values, event.getLevel().getBlockState(event.getPos()), event.getPos());
        EventRuntime.dispatch("block.right_clicked", values, player, cancelOf(event));
    }

    @SubscribeEvent
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Map<String, Object> values = playerValues(player);
        values.put("item.id", BuiltInRegistries.ITEM.getKey(event.getItemStack().getItem()).toString());
        EventRuntime.dispatch("item.right_clicked", values, player, cancelOf(event));
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.level.isClientSide()) {
            return;
        }
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("level.time", (double) event.level.getGameTime());
        values.put("level.dimension", event.level.dimension().location().toString());
        EventRuntime.dispatch("level.tick", values, null, null);
    }

    @SubscribeEvent
    public static void onLeftClickBlock(PlayerInteractEvent.LeftClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Map<String, Object> values = playerValues(player);
        blockValues(values, event.getLevel().getBlockState(event.getPos()), event.getPos());
        EventRuntime.dispatch("block.left_clicked", values, player, cancelOf(event));
    }

    @SubscribeEvent
    public static void onFarmlandTrample(BlockEvent.FarmlandTrampleEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Map<String, Object> values = playerValues(player);
        blockValues(values, event.getState(), event.getPos());
        EventRuntime.dispatch("block.farmland_trampled", values, player, cancelOf(event));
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
        Map<String, Object> values = entityValues(event.getEntity());
        ServerPlayer player = event.getEntity() instanceof ServerPlayer serverPlayer
                ? serverPlayer : null;
        EventRuntime.dispatch("entity.death", values, player, null);
    }

    @SubscribeEvent
    public static void onEntityJoin(net.minecraftforge.event.entity.EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) {
            return;
        }
        EventRuntime.dispatch("entity.spawned", entityValues(event.getEntity()), null, null);
    }

    @SubscribeEvent
    public static void onAdvancement(
            net.minecraftforge.event.entity.player.AdvancementEvent.AdvancementEarnEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Map<String, Object> values = playerValues(player);
        values.put("advancement.id", event.getAdvancement().id().toString());
        EventRuntime.dispatch("player.advancement", values, player, null);
    }

    @SubscribeEvent
    public static void onContainerOpen(net.minecraftforge.event.entity.player.PlayerContainerEvent.Open event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Map<String, Object> values = playerValues(player);
        values.put("container.size", (double) event.getContainer().slots.size());
        EventRuntime.dispatch("chest.opened", values, player, null);
    }

    @SubscribeEvent
    public static void onContainerClose(net.minecraftforge.event.entity.player.PlayerContainerEvent.Close event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Map<String, Object> values = playerValues(player);
        values.put("container.size", (double) event.getContainer().slots.size());
        EventRuntime.dispatch("chest.closed", values, player, null);
    }

    @SubscribeEvent
    public static void onLevelLoad(net.minecraftforge.event.level.LevelEvent.Load event) {
        if (!(event.getLevel() instanceof net.minecraft.server.level.ServerLevel level)) {
            return;
        }
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("level.dimension", level.dimension().location().toString());
        EventRuntime.dispatch("level.loaded", values, null, null);
    }

    @SubscribeEvent
    public static void onLevelUnload(net.minecraftforge.event.level.LevelEvent.Unload event) {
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
    public static void onServerStopping(net.minecraftforge.event.server.ServerStoppingEvent event) {
        EventRuntime.dispatch("server.stopping", new LinkedHashMap<>(), null, null);
    }

    @SubscribeEvent
    public static void onItemPickup(net.minecraftforge.event.entity.player.EntityItemPickupEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Map<String, Object> values = playerValues(player);
        var stack = event.getItem().getItem();
        values.put("item.id", BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
        values.put("count", (double) stack.getCount());
        EventRuntime.dispatch("item.picked_up", values, player, cancelOf(event));
    }

    @SubscribeEvent
    public static void onItemToss(net.minecraftforge.event.entity.item.ItemTossEvent event) {
        if (!(event.getPlayer() instanceof ServerPlayer player)) {
            return;
        }
        Map<String, Object> values = playerValues(player);
        var stack = event.getEntity().getItem();
        values.put("item.id", BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
        values.put("count", (double) stack.getCount());
        EventRuntime.dispatch("item.dropped", values, player, cancelOf(event));
    }

    @SubscribeEvent
    public static void onExplosion(net.minecraftforge.event.level.ExplosionEvent.Detonate event) {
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
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) {
            return;
        }
        EventRuntime.dispatch("player.tick", playerValues(player), player, null);
    }

    @SubscribeEvent
    public static void onSleep(net.minecraftforge.event.entity.player.PlayerSleepInBedEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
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

    /** {@code cancel} works on every Forge event that implements the cancellable interface. */
    private static Runnable cancelOf(net.minecraftforge.eventbus.api.Event event) {
        return () -> event.setCanceled(true);
    }

    private static Map<String, Object> playerValues(ServerPlayer player) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("player.name", player.getGameProfile().getName());
        values.put("player.health", (double) player.getHealth());
        values.put("player.level", (double) player.experienceLevel);
        return values;
    }

    private static void blockValues(Map<String, Object> values,
                                    net.minecraft.world.level.block.state.BlockState state,
                                    net.minecraft.core.BlockPos pos) {
        values.put("block.id", BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString());
        values.put("block.x", (double) pos.getX());
        values.put("block.y", (double) pos.getY());
        values.put("block.z", (double) pos.getZ());
    }
}
