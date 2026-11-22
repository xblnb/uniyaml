package com.uniyaml.fabric;

import java.util.LinkedHashMap;
import java.util.Map;

import com.uniyaml.runtime.EventRuntime;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/** Fabric event wiring. */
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

        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (entity instanceof ServerPlayer player) {
                Map<String, Object> values = UniYamlFabric.playerValues(player);
                values.put("player.x", player.getX());
                EventRuntime.dispatch("player.death", values, player, null);
            }
        });

        // 1.20.1 Fabric API has no AFTER_DAMAGE; ALLOW_DAMAGE is used instead:
        // Also before damage; returning true lets it through.
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
            Map<String, Object> values = new LinkedHashMap<>();
            values.put("entity.type", BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString());
            values.put("entity.health", (double) entity.getHealth());
            ServerPlayer player = entity instanceof ServerPlayer serverPlayer ? serverPlayer : null;
            EventRuntime.dispatch("entity.hurt", values, player, null);
            return true;
        });

        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) ->
                EventRuntime.dispatch("player.respawn", UniYamlFabric.playerValues(newPlayer),
                        newPlayer, null));

        PlayerBlockBreakEvents.AFTER.register((world, player, pos, state, blockEntity) -> {
            if (player instanceof ServerPlayer serverPlayer) {
                Map<String, Object> values = UniYamlFabric.playerValues(serverPlayer);
                blockValues(values, state, pos);
                EventRuntime.dispatch("block.break", values, serverPlayer, null);
            }
        });

        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            if (player instanceof ServerPlayer serverPlayer && !world.isClientSide()) {
                Map<String, Object> values = UniYamlFabric.playerValues(serverPlayer);
                blockValues(values, world.getBlockState(hit.getBlockPos()), hit.getBlockPos());
                EventRuntime.dispatch("block.right_clicked", values, serverPlayer, null);
            }
            return InteractionResult.PASS;
        });

        UseItemCallback.EVENT.register((player, world, hand) -> {
            if (player instanceof ServerPlayer serverPlayer && !world.isClientSide()) {
                Map<String, Object> values = UniYamlFabric.playerValues(serverPlayer);
                ItemStack stack = player.getItemInHand(hand == null ? InteractionHand.MAIN_HAND : hand);
                values.put("item.id", BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
                EventRuntime.dispatch("item.right_clicked", values, serverPlayer, null);
            }
            return InteractionResultHolder.pass(player.getItemInHand(hand == null
                    ? InteractionHand.MAIN_HAND : hand));
        });
    }

    private static void blockValues(Map<String, Object> values, BlockState state, BlockPos pos) {
        values.put("block.id", BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString());
        values.put("block.x", (double) pos.getX());
        values.put("block.y", (double) pos.getY());
        values.put("block.z", (double) pos.getZ());
    }
}
