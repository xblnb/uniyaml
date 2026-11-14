package com.uniyaml.script;

import java.nio.file.Path;
import java.util.Map;

/**
 * 一个成功解析的脚本文件。
 *
 * @param path 文件路径
 * @param root 根映射，键为指令 id
 */
public record ScriptFile(Path path, Map<String, Object> root) {
}
