package com.uniyaml.runtime;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.mojang.logging.LogUtils;
import com.uniyaml.core.event.EventBinding;
import com.uniyaml.core.event.EventBindings;
import com.uniyaml.core.event.Evaluator;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.ICancellableEvent;
import org.slf4j.Logger;

/**
 * 事件派发器：条件求值 → 依次执行动作 → 按需取消事件。
 *
 * <p>设计要点：</p>
 * <ul>
 *   <li>没有绑定的事件直接返回，事件热路径零开销；</li>
 *   <li>一条绑定出错不影响其它绑定；</li>
 *   <li>错误按「脚本位置 + 异常类型」5 秒节流，避免每 tick 刷屏。</li>
 * </ul>
 */
public final class EventRuntime {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long THROTTLE_MILLIS = 5_000;

    private static final Map<String, Long> LAST_ERROR = new ConcurrentHashMap<>();

    private EventRuntime() {
    }

    public static void dispatch(String eventId, Map<String, Object> values,
                                ServerPlayer player, ICancellableEvent cancellable) {
        List<EventBinding> bindings = EventBindings.INSTANCE.get(eventId);
        if (bindings.isEmpty()) {
            return;
        }

        for (EventBinding binding : bindings) {
            EventContext context = new EventContext(values, player, cancellable);
            try {
                // 变量并入求值域：vars.<name> / pvar.<name>，未赋值按 0 处理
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

    /** 重载脚本后清空节流表，让新脚本的错误立即可见。 */
    public static void resetThrottle() {
        LAST_ERROR.clear();
    }
}
