package com.uniyaml.core;

import java.nio.file.Path;

/** A file/line/column span. */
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
