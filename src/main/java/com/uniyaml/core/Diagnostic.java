package com.uniyaml.core;

/** One diagnostic: stable UY code, span, message and optional hint. */
public record Diagnostic(String code, Severity severity, SourceSpan span, String message, String hint) {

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
     * Renders as a caret snippet, e.g.:
     *
     * <pre>
     * error[UY002]: unknown field `process_time`
     *   --> script.yaml:7:5
     *    |
     *  7 |     process_time: 200
     *    |     ^^^^^^^^^^^^
     *    = Hint: available fields: processing_time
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
