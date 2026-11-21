package com.uniyaml.core;

/**
 * 一条诊断。带错误码、位置、可选提示。
 *
 * <p>错误码是稳定契约，文档和 issue 都可以按码检索：
 * UY001 未知指令、UY002 未知字段、UY003 缺少必填字段、
 * UY004 类型不匹配、UY005 语法错误、UY006 枚举取值非法、
 * UY007 根节点不是映射、UY008 重复键。</p>
 */
public record Diagnostic(String code, Severity severity, SourceSpan span, String message, String hint) {

    /** 构造时把消息/提示过一次中英对照：所有产生诊断的地方都自动受益。 */
    public Diagnostic {
        message = DocsMsg.msg(message);
        hint = DocsMsg.msg(hint);
    }

    public static Diagnostic error(String code, SourceSpan span, String message) {
        return new Diagnostic(code, Severity.ERROR, span, message, null);
    }

    public static Diagnostic warning(String code, SourceSpan span, String message) {
        return new Diagnostic(code, Severity.WARNING, span, message, null);
    }

    public Diagnostic withHint(String hint) {
        return new Diagnostic(code, severity, span, message, hint);
    }

    public boolean isError() {
        return severity == Severity.ERROR;
    }

    /**
     * 渲染成带 caret 的片段，示例：
     *
     * <pre>
     * error[UY002]: 未知字段 `process_time`
     *   --> script.yaml:7:5
     *    |
     *  7 |     process_time: 200
     *    |     ^^^^^^^^^^^^
     *    = 提示: 可用字段: processing_time
     * </pre>
     */
    public String render(SourceFile source) {
        StringBuilder out = new StringBuilder();
        out.append(severity.label()).append('[').append(code).append("]: ").append(message).append('\n');
        out.append("  --> ").append(span.location()).append('\n');

        String lineText = source.line(span.startLine());
        if (!lineText.isEmpty()) {
            int numberWidth = Math.max(2, String.valueOf(span.startLine()).length());
            String gutter = " ".repeat(numberWidth);

            out.append(gutter).append(" |\n");
            out.append(String.format("%" + numberWidth + "d", span.startLine()))
                    .append(" | ").append(lineText).append('\n');

            int prefixChars = Math.min(Math.max(span.startColumn() - 1, 0), lineText.length());
            int indent = visualWidth(lineText.substring(0, prefixChars));
            int caret = visualWidth(lineText.substring(prefixChars,
                    Math.min(prefixChars + span.caretWidth(), lineText.length())));

            out.append(gutter).append(" | ").append(" ".repeat(indent))
                    .append("^".repeat(Math.max(caret, 1))).append('\n');
        }

        if (hint != null && !hint.isBlank()) {
            String[] lines = hint.split("\n", -1);
            out.append("  = ").append(DocsMsg.msg("提示: ")).append(lines[0]).append("\n");
            for (int i = 1; i < lines.length; i++) {
                out.append("          ").append(lines[i]).append('\n');
            }
        }
        return out.toString();
    }

    private static int visualWidth(String text) {
        int width = 0;
        for (int i = 0; i < text.length(); i++) {
            width += text.charAt(i) == '\t' ? 4 : 1;
        }
        return width;
    }
}
