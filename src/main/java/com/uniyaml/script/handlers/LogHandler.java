package com.uniyaml.script.handlers;

import java.util.List;

import com.mojang.logging.LogUtils;
import com.uniyaml.core.Instruction;
import com.uniyaml.script.ScriptContext;
import com.uniyaml.script.ScriptHandler;
import org.slf4j.Logger;

/** `log:` directive. */
public final class LogHandler implements ScriptHandler {

    private static final Logger LOGGER = LogUtils.getLogger();

    @Override
    public String id() {
        return "log";
    }

    @Override
    public void run(ScriptContext context, Instruction instruction) {
        Object value = instruction.value();
        if (value instanceof String message) {
            log(instruction, message);
            return;
        }
        if (value instanceof List<?> messages) {
            for (Object message : messages) {
                log(instruction, String.valueOf(message));
            }
            return;
        }
        throw new IllegalStateException("log 的取值没有通过校验: " + value);
    }

    private static void log(Instruction instruction, String message) {
        LOGGER.info("[UniYAML/{}] {}", instruction.span().file().getFileName(), message);
    }
}
