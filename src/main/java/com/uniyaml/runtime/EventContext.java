package com.uniyaml.runtime;

import java.util.Map;

import net.minecraft.server.level.ServerPlayer;


/** Per-event context. */
public final class EventContext {

    private final Map<String, Object> values;
    private final ServerPlayer player;
    private final Runnable cancelAction;
    private boolean cancelled;

    public EventContext(Map<String, Object> values, ServerPlayer player, Runnable cancelAction) {
        this.values = values;
        this.player = player;
        this.cancelAction = cancelAction;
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

    public void applyCancellation() {
        if (cancelled && cancelAction != null) {
            cancelAction.run();
        }
    }
}
