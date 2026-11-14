package com.uniyaml.script.handlers;

import java.nio.file.Path;
import java.util.List;

import com.mojang.logging.LogUtils;
import com.uniyaml.script.ScriptContext;
import com.uniyaml.script.ScriptHandler;
import org.slf4j.Logger;

/**
 * {@code log} 指令：把脚本里的信息打到日志，用于验证脚本目录、热重载是否生效。
 *
 * <pre>
 * log:
 *   - "UniYAML 已加载"
 *   - "第二条"
 * </pre>
 *
 * 也接受单个字符串：{@code log: "hello"}。
 */
public final class LogHandler implements ScriptHandler {

    private static final Logger LOGGER = LogUtils.getLogger();

    @Override
    public String id() {
        return "log";
    }

    @Override
    public void run(ScriptContext context, Path file, Object node) {
        if (node instanceof String message) {
            log(file, message);
            return;
        }
        if (node instanceof List<?> messages) {
            for (Object message : messages) {
                if (!(message instanceof String text)) {
                    throw new IllegalArgumentException("log 列表里的每一项都必须是字符串，实际为 " + typeOf(message));
                }
                log(file, text);
            }
            return;
        }
        throw new IllegalArgumentException("log 的值应为字符串或字符串列表，实际为 " + typeOf(node));
    }

    private static void log(Path file, String message) {
        LOGGER.info("[UniYAML/{}] {}", file.getFileName(), message);
    }

    private static String typeOf(Object value) {
        return value == null ? "null" : value.getClass().getSimpleName();
    }
}
