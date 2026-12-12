package com.uniyaml.runtime;

import com.mojang.logging.LogUtils;
import com.uniyaml.core.event.EventBinding;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;

/** Executes event actions. */
public final class Actions {

    private static final Logger LOGGER = LogUtils.getLogger();

    private Actions() {
    }

    public static void execute(EventContext context, EventBinding.ActionCall call) {
        switch (call.id()) {
            case "message" -> player(context, call).sendSystemMessage(TextParser.parse(render(context, text(call, "text"))));
            case "give" -> {
                ServerPlayer player = player(context, call);
                Item item = BuiltInRegistries.ITEM.get(com.uniyaml.compat.Ids.parse(text(call, "item")));
                if (item == net.minecraft.world.item.Items.AIR) {
                    throw new IllegalArgumentException("未知物品: " + text(call, "item"));
                }
                ItemStack stack = new ItemStack(item, number(call, "count", 1));
                if (!player.getInventory().add(stack)) {
                    player.drop(stack, false);
                }
            }
            case "heal" -> player(context, call).heal((float) decimal(call, "amount", 1));
            case "damage" -> {
                ServerPlayer player = player(context, call);
                player.hurt(player.damageSources().generic(), (float) decimal(call, "amount", 1));
            }
            case "run_command" -> run(context, text(call, "command"), call);
            case "run_function" -> run(context, "function " + text(call, "id"), call);
            case "sound" -> {
                ServerPlayer player = player(context, call);
                SoundEvent sound = BuiltInRegistries.SOUND_EVENT.get(com.uniyaml.compat.Ids.parse(text(call, "id")));
                player.level().playSound(null, player.blockPosition(), sound, SoundSource.PLAYERS,
                        (float) decimal(call, "volume", 1), (float) decimal(call, "pitch", 1));
            }
            case "title" -> {
                ServerPlayer player = player(context, call);
                if (player.connection == null) {
                    return;
                }
                String subtitle = call.fields().get("subtitle") instanceof String value ? value : "";
                if (!subtitle.isEmpty()) {
                    player.connection.send(new ClientboundSetSubtitleTextPacket(TextParser.parse(render(context, subtitle))));
                }
                player.connection.send(new ClientboundSetTitleTextPacket(TextParser.parse(render(context, text(call, "text")))));
            }
            case "effect" -> {
                ServerPlayer player = player(context, call);
                var holder = com.uniyaml.compat.Registries.holder(BuiltInRegistries.MOB_EFFECT,
                                com.uniyaml.compat.Ids.parse(text(call, "id")))
                        .orElseThrow(() -> new IllegalArgumentException("未知效果: " + text(call, "id")));
                int seconds = (int) Math.round(decimal(call, "seconds", 5));
                player.addEffect(com.uniyaml.compat.Effects.instance(
                        holder, seconds * 20, number(call, "amplifier", 0)));
            }
            case "xp" -> player(context, call).giveExperiencePoints(number(call, "amount", 1));
            case "set_block" -> {
                ServerPlayer player = player(context, call);
                net.minecraft.world.level.block.Block block = BuiltInRegistries.BLOCK
                        .get(com.uniyaml.compat.Ids.parse(text(call, "block")));
                net.minecraft.core.BlockPos pos = new net.minecraft.core.BlockPos(
                        number(call, "x", 0), number(call, "y", 0), number(call, "z", 0));
                player.level().setBlock(pos, block.defaultBlockState(), 3);
            }
            case "teleport" -> player(context, call).teleportTo(
                    decimal(call, "x", 0), decimal(call, "y", 0), decimal(call, "z", 0));
            case "set_var" -> {
                com.uniyaml.core.vars.Variables.INSTANCE.set(text(call, "name"), decimal(call, "value", 0));
                com.uniyaml.runtime.VariableStore.markDirty();
            }
            case "add_var" -> {
                com.uniyaml.core.vars.Variables.INSTANCE.add(text(call, "name"), decimal(call, "delta", 0));
                com.uniyaml.runtime.VariableStore.markDirty();
            }
            case "log_var" -> {
                String name = text(call, "name");
                LOGGER.info("[UniYAML] vars.{} = {}", name,
                        com.uniyaml.core.vars.Variables.INSTANCE.get(name));
            }
            case "set_pvar" -> {
                ServerPlayer player = player(context, call);
                com.uniyaml.core.vars.PlayerVariables.INSTANCE.set(uuid(player),
                        text(call, "name"), decimal(call, "value", 0));
                com.uniyaml.runtime.VariableStore.markDirty();
            }
            case "add_pvar" -> {
                ServerPlayer player = player(context, call);
                com.uniyaml.core.vars.PlayerVariables.INSTANCE.add(uuid(player),
                        text(call, "name"), decimal(call, "delta", 0));
                com.uniyaml.runtime.VariableStore.markDirty();
            }
            case "log_pvar" -> {
                ServerPlayer player = player(context, call);
                String name = text(call, "name");
                LOGGER.info("[UniYAML] pvar.{}[{}] = {}", name, player.getGameProfile().getName(),
                        com.uniyaml.core.vars.PlayerVariables.INSTANCE.get(uuid(player), name));
            }            case "log" -> LOGGER.info("[UniYAML] {}", render(context, text(call, "text")));
            case "cancel" -> context.cancel();
            default -> LOGGER.warn("UniYAML: 未知动作 `{}`（编译期应已拦截）", call.id());
        }
    }

    /**
     * Runs one command (or {@code function <id>}) as the player, captures the integer result and
     * optionally stores it, so a condition can read {@code vars.name} afterwards.
     */
    private static void run(EventContext context, String command, EventBinding.ActionCall call) {
        ServerPlayer player = context.player();
        net.minecraft.server.MinecraftServer server = player != null
                ? player.getServer()
                : com.uniyaml.platform.Platforms.get().currentServer();
        if (server == null) {
            throw new IllegalStateException("动作 `" + call.id() + "` 需要服务端上下文");
        }
        // Events like server.started have no player; run as the server console instead.
        net.minecraft.commands.CommandSourceStack source = player != null
                ? player.createCommandSourceStack()
                : server.createCommandSourceStack();
        com.uniyaml.UniYamlCommon.LOGGER.debug("UniYAML: 执行命令 [{}]", command);
        try {
            var parsed = server.getCommands().getDispatcher().parse(command, source);
            int result;
            try {
                result = server.getCommands().getDispatcher().execute(parsed);
            } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
                // A failing test such as "execute if entity @a" is a normal 0 result, not an error.
                result = 0;
            } catch (UnsupportedOperationException e) {
                // 1.21 routes some commands (function, ...) through the execution context; plain
                // Brigadier cannot run them, so fall back to the server's command path (void).
                server.getCommands().performCommand(parsed, command);
                result = 0;
            }
            Object store = call.fields().get("store");
            if (store != null) {
                String name = String.valueOf(store);
                if (name.startsWith("pvar.")) {
                    if (player == null) {
                        throw new IllegalArgumentException(
                                "动作 `" + call.id() + "` 的 store 写入 pvar 需要玩家上下文");
                    }
                    com.uniyaml.core.vars.PlayerVariables.INSTANCE.set(uuid(player),
                            name.substring("pvar.".length()), result);
                    com.uniyaml.runtime.VariableStore.markDirty();
                } else {
                    com.uniyaml.core.vars.Variables.INSTANCE.set(name, result);
                }
            }
        } catch (Exception e) {
            throw new IllegalArgumentException(
                    "命令执行失败: " + command + "（" + e.getMessage() + "）", e);
        }
    }

    private static String uuid(ServerPlayer player) {
        return player.getUUID().toString();
    }
    private static String render(EventContext context, String template) {
        return com.uniyaml.core.event.Templates.render(template, path -> {
            Object value = context.values().get(path);
            if (value != null) {
                return value;
            }
            if (path.startsWith("vars.")) {
                return com.uniyaml.core.vars.Variables.INSTANCE.get(path.substring("vars.".length()));
            }
            if (path.startsWith("pvar.") && context.player() != null) {
                return com.uniyaml.core.vars.PlayerVariables.INSTANCE.get(
                        context.player().getUUID().toString(), path.substring("pvar.".length()));
            }
            return null;
        });
    }
    private static ServerPlayer player(EventContext context, EventBinding.ActionCall call) {
        ServerPlayer player = context.player();
        if (player == null) {
            throw new IllegalStateException("动作 `" + call.id() + "` 需要玩家上下文，但该事件没有玩家");
        }
        return player;
    }

    private static String text(EventBinding.ActionCall call, String key) {
        Object value = call.fields().get(key);
        if (value == null) {
            throw new IllegalArgumentException("动作 `" + call.id() + "` 缺少字段 `" + key + "`");
        }
        return String.valueOf(value);
    }

    private static int number(EventBinding.ActionCall call, String key, int fallback) {
        return call.fields().get(key) instanceof Number number ? number.intValue() : fallback;
    }

    private static double decimal(EventBinding.ActionCall call, String key, double fallback) {
        return call.fields().get(key) instanceof Number number ? number.doubleValue() : fallback;
    }
}
