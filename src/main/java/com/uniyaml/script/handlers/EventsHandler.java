package com.uniyaml.script.handlers;

import com.mojang.logging.LogUtils;
import com.uniyaml.core.Instruction;
import com.uniyaml.core.event.EventBinding;
import com.uniyaml.core.event.EventBindings;
import com.uniyaml.script.ScriptContext;
import com.uniyaml.script.ScriptHandler;
import org.slf4j.Logger;

/**
 * {@code on:} 指令：把编译好的事件绑定登记起来。
 *
 * <p>执行器（把绑定挂到真实事件上）是下一步；现在先把结构、条件和动作都校验好并落库，
 * {@code /uniyaml events} 能看到它们。</p>
 */
public final class EventsHandler implements ScriptHandler {

    private static final Logger LOGGER = LogUtils.getLogger();

    @Override
    public String id() {
        return "on";
    }

    @Override
    public void run(ScriptContext context, Instruction instruction) {
        if (!(instruction.value() instanceof java.util.List<?> bindings)) {
            throw new IllegalStateException("on 指令的值没有通过校验");
        }
        for (Object value : bindings) {
            if (value instanceof EventBinding binding) {
                EventBindings.INSTANCE.add(binding);
                LOGGER.info("[UniYAML/{}] 绑定事件 {}（{} 个条件，{} 个动作）",
                        instruction.span().file().getFileName(), binding.eventId(),
                        binding.conditions().size(), binding.actions().size());
            }
        }
    }
}
