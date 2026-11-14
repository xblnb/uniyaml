package com.uniyaml.script;

import java.nio.file.Path;

import com.uniyaml.core.Instruction;

/**
 * 一类脚本指令的执行者。
 *
 * <p>指令的<b>形状与字段</b>由 {@link com.uniyaml.core.Directive} 定义并已完成校验，
 * 到这里拿到的 {@link Instruction} 一定是合法值；实现类只关心"做什么"。</p>
 */
public interface ScriptHandler {

    /** 与 {@code Directive.id()} 对应，例如 {@code log}。 */
    String id();

    /**
     * 执行指令。
     *
     * @param context     当前加载上下文
     * @param instruction 已校验的指令（含源码位置，抛异常时用它的 span 报错）
     */
    void run(ScriptContext context, Instruction instruction) throws Exception;
}
