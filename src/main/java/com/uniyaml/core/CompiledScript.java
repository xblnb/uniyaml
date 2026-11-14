package com.uniyaml.core;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 一个文件的编译结果。
 *
 * <p>规则：有 ERROR 的文件整份不生效（其余文件照常应用），这是"改坏一个不毁全局"的基础。</p>
 */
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

    /** 把所有诊断渲染成可直接打印的多行文本。 */
    public String renderDiagnostics() {
        return diagnostics.stream()
                .map(diagnostic -> diagnostic.render(source))
                .collect(Collectors.joining("\n"));
    }
}
