package com.uniyaml.runtime;

import java.util.Map;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.ICancellableEvent;

/** 一次事件派发的上下文：属性值、触发玩家（可能为空）、可取消句柄。 */
public final class EventContext {

    private final Map<String, Object> values;
    private final ServerPlayer player;
    private final ICancellableEvent cancellable;
    private boolean cancelled;

    public EventContext(Map<String, Object> values, ServerPlayer player, ICancellableEvent cancellable) {
        this.values = values;
        this.player = player;
        this.cancellable = cancellable;
    }

    public Map<String, Object> values() {
        return values;
    }

    public ServerPlayer player() {
        return player;
    }

    public void cancel() {
        this.cancelled = true;
    }

    public boolean cancelled() {
        return cancelled;
    }

    /** 所有动作执行完后由派发器调用：真正取消事件。 */
    public void applyCancellation() {
        if (cancelled && cancellable != null) {
            cancellable.setCanceled(true);
        }
    }
}
