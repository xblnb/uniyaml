package com.uniyaml.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

/**
 * 一份脚本文件的内容。报错渲染需要回读具体行，所以文本要留着。
 *
 * <p>构造函数会去掉 UTF-8 BOM：Windows 记事本默认写 BOM，不去掉的话第一个键会变成
 * {@code \uFEFFitems}，报"未知指令"——那是编辑器的问题，不该让作者背。</p>
 */
public record SourceFile(Path path, String text) {

    public SourceFile {
        if (text != null && !text.isEmpty() && text.charAt(0) == '\uFEFF') {
            text = text.substring(1);
        }
    }

    public static SourceFile read(Path path) throws IOException {
        return new SourceFile(path, Files.readString(path, StandardCharsets.UTF_8));
    }

    /** 取第 {@code line} 行（1 基），不存在返回空串。 */
    public String line(int line) {
        Optional<String> found = text.lines().skip(Math.max(0, line - 1L)).findFirst();
        return found.orElse("").replace("\r", "");
    }
}
