package com.uniyaml.runtime;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.mojang.logging.LogUtils;
import com.uniyaml.core.event.EventBinding;
import com.uniyaml.core.event.EventBindings;
import com.uniyaml.core.event.Evaluator;
import net.minecraft.server.level.ServerPlayer;

import org.slf4j.Logger;

/** Dispatches game events to scripts. */
public final class EventRuntime {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long THROTTLE_MILLIS = 5_000;

    private static final Map<String, Long> LAST_ERROR = new ConcurrentHashMap<>();

    private EventRuntime() {
    }

    public static void dispatch(String eventId, Map<String, Object> values,
                                ServerPlayer player, Runnable cancelAction) {
        List<EventBinding> bindings = EventBindings.INSTANCE.get(eventId);
        if (bindings.isEmpty()) {
            return;
        }

        for (EventBinding binding : bindings) {
            EventContext context = new EventContext(values, player, cancelAction);
            try {
                Map<String, Object> evaluationValues = new java.util.LinkedHashMap<>(values);
                evaluationValues.putAll(com.uniyaml.core.vars.Variables.INSTANCE.asEvaluationValues());
                if (player != null) {
                    evaluationValues.putAll(com.uniyaml.core.vars.PlayerVariables.INSTANCE
                            .asEvaluationValues(player.getUUID().toString()));
                }

                if (!Evaluator.allConditions(binding.conditions(), evaluationValues)) {
                    continue;
                }
                for (EventBinding.ActionCall action : binding.actions()) {
                    Actions.execute(context, action);
                }
                context.applyCancellation();
            } catch (Exception e) {
                report(binding, e);
            }
        }
    }

    private static void report(EventBinding binding, Exception error) {
        String key = binding.span().shortLocation() + "|" + error.getClass().getSimpleName();
        long now = System.currentTimeMillis();
        Long last = LAST_ERROR.get(key);
        if (last != null && now - last < THROTTLE_MILLIS) {
            return;
        }
        LAST_ERROR.put(key, now);
        LOGGER.error("UniYAML: 事件 `{}` 处理失败（{}）", binding.eventId(),
                binding.span().shortLocation(), error);
    }

    public static void resetThrottle() {
        LAST_ERROR.clear();
    }
}
