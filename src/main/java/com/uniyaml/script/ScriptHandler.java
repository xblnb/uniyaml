package com.uniyaml.script;

import java.nio.file.Path;

/**
 * 一类脚本指令的处理者。
 *
 * <p>实现类在 {@link ScriptManager} 构造时注册；{@link #id()} 即 YAML 里使用的键名。
 * 后续的配方、物品、事件订阅等能力都通过实现该接口接入。</p>
 */
public interface ScriptHandler {

    /** YAML 顶层键名，例如 {@code log}。 */
    String id();

    /**
     * 执行指令。
     *
     * @param context 当前加载上下文
     * @param file    指令所在的脚本文件（用于报错定位）
     * @param node    该指令的 YAML 值
     */
    void run(ScriptContext context, Path file, Object node) throws Exception;
}
