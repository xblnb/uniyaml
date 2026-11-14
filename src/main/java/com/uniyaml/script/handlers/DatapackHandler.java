package com.uniyaml.script.handlers;

import java.util.Map;

import com.mojang.logging.LogUtils;
import com.uniyaml.core.Instruction;
import com.uniyaml.core.ScriptData;
import com.uniyaml.script.ScriptContext;
import com.uniyaml.script.ScriptHandler;
import org.slf4j.Logger;

/**
 * {@code datapack} 指令：把 YAML 里写的任意数据包/资源包 JSON 放进内存数据包。
 *
 * <p>YAML 是 JSON 的超集，所以战利品表、进度、模型、blockstate 这些还没有专用指令的内容，
 * 都可以先原样写进来，等专用指令成熟后再逐步替换。</p>
 */
public final class DatapackHandler implements ScriptHandler {

    private static final Logger LOGGER = LogUtils.getLogger();

    @Override
    public String id() {
        return "datapack";
    }

    @Override
    public void run(ScriptContext context, Instruction instruction) {
        if (!(instruction.value() instanceof Map<?, ?> files)) {
            throw new IllegalStateException("datapack 指令的值没有通过校验");
        }

        files.forEach((path, json) -> ScriptData.INSTANCE.put(
                instruction.span().file(), String.valueOf(path), String.valueOf(json)));

        LOGGER.info("[UniYAML/{}] 写入 {} 个数据包文件",
                instruction.span().file().getFileName(), files.size());
    }
}
