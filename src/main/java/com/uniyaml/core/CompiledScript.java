package com.uniyaml.core;

import java.util.List;
import java.util.stream.Collectors;

/** Result of compiling one script: generated data, diagnostics and timing. */
public record CompiledScript(SourceFile source, List<Instruction> instructions, List<Diagnostic> diagnostics) {

    public boolean hasErrors() {
        return diagnostics.stream().anyMatch(Diagnostic::isError);
    }

    public long errorCount() {
        return diagnostics.stream().filter(Diagnostic::isError).count();
    }

    public long warningCount() {
        return diagnostics.stream().filter(diagnostic -> !diagnostic.isError()).count();
    }

    public String renderDiagnostics() {
        return diagnostics.stream()
                .map(diagnostic -> diagnostic.render(source))
                .collect(Collectors.joining("\n"));
    }
}
