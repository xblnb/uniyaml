package com.uniyaml.core;

import java.nio.file.Path;

/**
 * 源码位置：文件 + 起止行列（1 基）。
 *
 * <p>整个编译链路都携带它：解析出的节点、校验错误、编译后的指令，
 * 这样运行期异常也能反查回 YAML 的具体行列。</p>
 */
public record SourceSpan(Path file, int startLine, int startColumn, int endLine, int endColumn) {

    public static SourceSpan point(Path file, int line, int column) {
        return new SourceSpan(file, line, column, line, column);
    }

    /** {@code path:line:col}。 */
    public String location() {
        return file + ":" + startLine + ":" + startColumn;
    }

    public String shortLocation() {
        return file.getFileName() + ":" + startLine + ":" + startColumn;
    }

    /** 单行 span 的插入符宽度；跨行时只标一个字符，避免画出天桥。 */
    public int caretWidth() {
        if (endLine != startLine) {
            return 1;
        }
        return Math.max(endColumn - startColumn, 1);
    }

    public SourceSpan merge(SourceSpan other) {
        return new SourceSpan(file,
                Math.min(startLine, other.startLine),
                startLine <= other.startLine ? startColumn : other.startColumn,
                Math.max(endLine, other.endLine),
                endLine >= other.endLine ? endColumn : other.endColumn);
    }
}
