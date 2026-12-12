package com.uniyaml.fabric;

import java.util.LinkedHashMap;
import java.util.Map;

import com.uniyaml.runtime.EventRuntime;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Fabric event wiring.
 *
 * <p>Every dispatch that has a cancellable Fabric callback passes a cancel action, so {@code cancel}
 * behaves the same as on NeoForge. {@code block.placed} has no Fabric API callback, so it stays
 * NeoForge-only and the loader reports it as unsupported instead of silently doing nothing.
 */
final class FabricEvents {

    private FabricEvents() {
    }

    static void register() {
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
                EventRuntime.dispatch("player.logged_in",
                        UniYamlFabric.playerValues(handler.player), handler.player, null));

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            Map<String, Object> values = new LinkedHashMap<>();
            values.put("player.name", handler.player.getGameProfile().getName());
            EventRuntime.dispatch("player.logged_out", values, handler.player, null);
        });

        // ALLOW_DEATH (not AFTER_DEATH) so "cancel" can keep the player alive, like NeoForge.
        ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
            if (!(entity instanceof ServerPlayer player)) {
                return true;
            }
            Map<String, Object> values = UniYamlFabric.playerValues(player);
            values.put("player.x", player.getX());
            boolean[] allow = {true};
            EventRuntime.dispatch("player.death", values, player, () -> allow[0] = false);
            return allow[0];
        });

        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
            Map<String, Object> values = new LinkedHashMap<>();
            values.put("entity.type", BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString());
            values.put("entity.health", (double) entity.getHealth());
            ServerPlayer player = entity instanceof ServerPlayer serverPlayer ? serverPlayer : null;
            boolean[] allow = {true};
            EventRuntime.dispatch("entity.hurt", values, player, () -> allow[0] = false);
            return allow[0];
        });

        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) ->
                EventRuntime.dispatch("player.respawn", UniYamlFabric.playerValues(newPlayer),
                        newPlayer, null));

        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, blockEntity) -> {
            if (!(player instanceof ServerPlayer serverPlayer)) {
                return true;
            }
            Map<String, Object> values = UniYamlFabric.playerValues(serverPlayer);
            blockValues(values, state, pos);
            boolean[] allow = {true};
            EventRuntime.dispatch("block.break", values, serverPlayer, () -> allow[0] = false);
            return allow[0];
        });

        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            if (!(player instanceof ServerPlayer serverPlayer) || world.isClientSide()) {
                return InteractionResult.PASS;
            }
            Map<String, Object> values = UniYamlFabric.playerValues(serverPlayer);
            blockValues(values, world.getBlockState(hit.getBlockPos()), hit.getBlockPos());
            boolean[] cancel = {false};
            EventRuntime.dispatch("block.right_clicked", values, serverPlayer, () -> cancel[0] = true);
            return cancel[0] ? InteractionResult.FAIL : InteractionResult.PASS;
        });

        UseItemCallback.EVENT.register((player, world, hand) -> {
            ItemStack stack = player.getItemInHand(hand == null ? InteractionHand.MAIN_HAND : hand);
            if (!(player instanceof ServerPlayer serverPlayer) || world.isClientSide()) {
                return InteractionResultHolder.pass(stack);
            }
            Map<String, Object> values = UniYamlFabric.playerValues(serverPlayer);
            values.put("item.id", BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
            boolean[] cancel = {false};
            EventRuntime.dispatch("item.right_clicked", values, serverPlayer, () -> cancel[0] = true);
            return cancel[0] ? InteractionResultHolder.fail(stack) : InteractionResultHolder.pass(stack);
        });

        ServerMessageEvents.ALLOW_CHAT_MESSAGE.register((message, sender, params) -> {
            Map<String, Object> values = UniYamlFabric.playerValues(sender);
            values.put("message", message);
            boolean[] allow = {true};
            EventRuntime.dispatch("player.chat", values, sender, () -> allow[0] = false);
            return allow[0];
        });

        ServerTickEvents.END_WORLD_TICK.register(world -> {
            if (world.isClientSide()) {
                return;
            }
            Map<String, Object> values = new LinkedHashMap<>();
            values.put("level.time", (double) world.getGameTime());
            values.put("level.dimension", world.dimension().location().toString());
            EventRuntime.dispatch("level.tick", values, null, null);
        });

        net.fabricmc.fabric.api.event.player.AttackBlockCallback.EVENT.register(
                (player, world, hand, pos, direction) -> {
                    if (!(player instanceof ServerPlayer serverPlayer) || world.isClientSide()) {
                        return InteractionResult.PASS;
                    }
                    Map<String, Object> values = UniYamlFabric.playerValues(serverPlayer);
                    blockValues(values, world.getBlockState(pos), pos);
                    boolean[] cancel = {false};
                    EventRuntime.dispatch("block.left_clicked", values, serverPlayer,
                            () -> cancel[0] = true);
                    return cancel[0] ? InteractionResult.FAIL : InteractionResult.PASS;
                });

        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            Map<String, Object> values = new LinkedHashMap<>();
            values.put("entity.type", BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString());
            values.put("entity.x", entity.getX());
            values.put("entity.y", entity.getY());
            values.put("entity.z", entity.getZ());
            EventRuntime.dispatch("entity.death", values, null, null);
        });

        net.fabricmc.fabric.api.event.lifecycle.v1.ServerWorldEvents.LOAD.register((server, world) -> {
            Map<String, Object> values = new LinkedHashMap<>();
            values.put("level.dimension", world.dimension().location().toString());
            EventRuntime.dispatch("level.loaded", values, null, null);
        });

        net.fabricmc.fabric.api.event.lifecycle.v1.ServerWorldEvents.UNLOAD.register((server, world) -> {
            Map<String, Object> values = new LinkedHashMap<>();
            values.put("level.dimension", world.dimension().location().toString());
            EventRuntime.dispatch("level.unloaded", values, null, null);
        });

        net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD
                .register((player, origin, destination) -> {
                    Map<String, Object> values = UniYamlFabric.playerValues(player);
                    values.put("from", origin.dimension().location().toString());
                    values.put("to", destination.dimension().location().toString());
                    EventRuntime.dispatch("player.dimension_changed", values, player, null);
                });

        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPING
                .register(server -> EventRuntime.dispatch("server.stopping",
                        new LinkedHashMap<>(), null, null));

        // Fabric has no per-player tick callback, so player.tick is driven off the server tick.
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                EventRuntime.dispatch("player.tick", UniYamlFabric.playerValues(player), player, null);
            }
        });

        net.fabricmc.fabric.api.entity.event.v1.EntitySleepEvents.START_SLEEPING
                .register((entity, pos) -> {
                    if (!(entity instanceof ServerPlayer player)) {
                        return;
                    }
                    Map<String, Object> values = UniYamlFabric.playerValues(player);
                    values.put("block.x", (double) pos.getX());
                    values.put("block.y", (double) pos.getY());
                    values.put("block.z", (double) pos.getZ());
                    EventRuntime.dispatch("player.sleep", values, player, null);
                });
    }

    private static void blockValues(Map<String, Object> values, BlockState state, BlockPos pos) {
        values.put("block.id", BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString());
        values.put("block.x", (double) pos.getX());
        values.put("block.y", (double) pos.getY());
        values.put("block.z", (double) pos.getZ());
    }
}
