package com.uniyaml.cli;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import com.uniyaml.core.CompiledScript;
import com.uniyaml.core.Diagnostic;
import com.uniyaml.core.DirectiveRegistry;
import com.uniyaml.core.SchemaGenerator;
import com.uniyaml.core.ScriptCompiler;
import com.uniyaml.core.SourceFile;

/**
 * 离线 lint：不启动游戏，直接校验脚本目录。
 *
 * <pre>
 * java -cp uniyaml-core.jar:snakeyaml.jar com.uniyaml.cli.LintMain [--schema] [--strict] &lt;路径...&gt;
 * </pre>
 *
 * <p>这是把反馈环压缩到"保存即校验"的关键：解析 + 校验一个文件通常只有几毫秒，
 * 编辑器保存钩子、CI、pre-commit 都能直接用。</p>
 */
public final class LintMain {

    private LintMain() {
    }

    public static void main(String[] args) {
        PrintStream out = new PrintStream(System.out, true, StandardCharsets.UTF_8);
        List<String> targets = new ArrayList<>();
        boolean schemaOnly = false;

        for (String arg : args) {
            if (arg.equals("--schema")) {
                schemaOnly = true;
            } else if (!arg.isBlank()) {
                targets.add(arg);
            }
        }

        DirectiveRegistry registry = DirectiveRegistry.builtin();

        if (schemaOnly) {
            out.println(SchemaGenerator.toJson(registry));
            return;
        }

        if (targets.isEmpty()) {
            targets.add(Path.of("config", "uniyaml", "scripts").toString());
        }

        List<Path> files = collect(targets);
        if (files.isEmpty()) {
            out.println("没有找到任何 .yaml / .yml 脚本（查找路径: " + String.join(", ", targets) + "）");
            return;
        }

        ScriptCompiler compiler = new ScriptCompiler(registry);
        int errors = 0;
        int warnings = 0;
        int failedFiles = 0;
        long started = System.nanoTime();

        for (Path file : files) {
            CompiledScript compiled;
            try {
                compiled = compiler.compile(SourceFile.read(file));
            } catch (IOException e) {
                out.println("error[UY009]: 无法读取 " + file + ": " + e.getMessage());
                errors++;
                failedFiles++;
                continue;
            }

            if (compiled.diagnostics().isEmpty()) {
                continue;
            }

            out.println(compiled.renderDiagnostics());
            errors += (int) compiled.errorCount();
            warnings += (int) compiled.warningCount();
            if (compiled.hasErrors()) {
                failedFiles++;
            }
        }

        long elapsedMillis = (System.nanoTime() - started) / 1_000_000;

        out.printf("%n共 %d 个文件，%d 个通过，%d 个有错误；错误 %d 条，警告 %d 条，用时 %d ms%n",
                files.size(), files.size() - failedFiles, failedFiles, errors, warnings, elapsedMillis);

        if (errors > 0) {
            System.exit(1);
        }
    }

    private static List<Path> collect(List<String> targets) {
        List<Path> files = new ArrayList<>();
        for (String target : targets) {
            Path path = Path.of(target);
            if (Files.isRegularFile(path)) {
                if (isYaml(path)) {
                    files.add(path);
                }
                continue;
            }
            if (!Files.isDirectory(path)) {
                System.err.println("跳过不存在的路径: " + path);
                continue;
            }
            try (Stream<Path> walk = Files.walk(path)) {
                walk.filter(Files::isRegularFile).filter(LintMain::isYaml).forEach(files::add);
            } catch (IOException e) {
                System.err.println("无法遍历 " + path + ": " + e.getMessage());
            }
        }
        files.sort(Comparator.comparing(Path::toString));
        return files;
    }

    private static boolean isYaml(Path path) {
        String name = path.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
        return name.endsWith(".yaml") || name.endsWith(".yml");
    }
}
