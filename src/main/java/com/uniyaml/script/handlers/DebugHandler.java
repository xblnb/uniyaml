package com.uniyaml.script.handlers;

import com.mojang.logging.LogUtils;
import com.uniyaml.core.Instruction;
import com.uniyaml.script.ScriptContext;
import com.uniyaml.script.ScriptHandler;
import org.slf4j.Logger;

/**
 * {@code debug} 指令：按级别输出带标记的日志，用于排查某段脚本是否被执行。
 *
 * <pre>
 * debug:
 *   name: "启动检查"
 *   level: warn     # info / warn / error
 * </pre>
 */
public final class DebugHandler implements ScriptHandler {

    private static final Logger LOGGER = LogUtils.getLogger();

    @Override
    public String id() {
        return "debug";
    }

    @Override
    public void run(ScriptContext context, Instruction instruction) {
        String name = String.valueOf(instruction.fields().get("name"));
        String level = String.valueOf(instruction.fields().getOrDefault("level", "info"));

        switch (level) {
            case "warn" -> LOGGER.warn("[UniYAML/debug] {}", name);
            case "error" -> LOGGER.error("[UniYAML/debug] {}", name);
            default -> LOGGER.info("[UniYAML/debug] {}", name);
        }
    }
}
