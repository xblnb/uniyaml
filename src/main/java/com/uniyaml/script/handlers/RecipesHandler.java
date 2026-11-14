package com.uniyaml.script.handlers;

import java.util.Map;

import com.mojang.logging.LogUtils;
import com.uniyaml.core.Instruction;
import com.uniyaml.core.ScriptData;
import com.uniyaml.script.ScriptContext;
import com.uniyaml.script.ScriptHandler;
import org.slf4j.Logger;

/**
 * {@code recipes} 指令：把编译期已经校验并生成好的配方 JSON 放进内存数据包。
 *
 * <p>这里不再做任何校验——校验在编译期完成；运行时只负责登记资源路径。
 * 后续的虚拟 {@code PackResources} 会从这里读取内容。</p>
 */
public final class RecipesHandler implements ScriptHandler {

    private static final Logger LOGGER = LogUtils.getLogger();

    @Override
    public String id() {
        return "recipes";
    }

    @Override
    public void run(ScriptContext context, Instruction instruction) {
        if (!(instruction.value() instanceof Map<?, ?> recipes)) {
            throw new IllegalStateException("recipes 指令的值没有通过校验");
        }

        recipes.forEach((path, json) -> ScriptData.INSTANCE.put(
                instruction.span().file(), String.valueOf(path), String.valueOf(json)));

        LOGGER.info("[UniYAML/{}] 生成 {} 个配方", instruction.span().file().getFileName(), recipes.size());
    }
}
