package com.uniyaml.script;

import java.nio.file.Path;

/**
 * 一条脚本错误。加载时逐条收集，而不是第一次出错就整体失败。
 *
 * @param file      出错的文件
 * @param directive 出错的指令名；解析/扫描阶段的错误用 {@code <parse>}、{@code <scan>} 等占位
 * @param message   人类可读的错误说明
 */
public record ScriptError(Path file, String directive, String message) {
}
