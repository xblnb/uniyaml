package com.uniyaml.script;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import com.mojang.logging.LogUtils;
import com.uniyaml.core.CompiledScript;
import com.uniyaml.core.Diagnostic;
import com.uniyaml.core.DirectiveRegistry;
import com.uniyaml.core.Instruction;
import com.uniyaml.core.SchemaGenerator;
import com.uniyaml.core.ScriptCompiler;
import com.uniyaml.core.SourceFile;
import com.uniyaml.core.SourceSpan;
import net.minecraft.server.MinecraftServer;
import net.neoforged.fml.loading.FMLPaths;
import org.slf4j.Logger;

/**
 * 脚本目录的扫描、编译与执行。
 *
 * <p>编译交给 {@link ScriptCompiler}（不依赖 Minecraft，可离线跑），这里只负责：
 * 找文件、把编译结果分发给 {@link ScriptHandler}、把错误汇总上去。</p>
 *
 * <p>隔离策略：一个有错误的文件整份不生效，其余文件照常执行——
 * 改坏一份脚本不会把整个包一起弄废。</p>
 */
public final class ScriptManager {

    public static final ScriptManager INSTANCE = new ScriptManager();

    /** 相对 {@code FMLPaths.CONFIGDIR} 的脚本目录。 */
    private static final String SCRIPT_DIR = "uniyaml/scripts";

    private static final String SCHEMA_FILE = "uniyaml/uniyaml.schema.json";

    private static final Logger LOGGER = LogUtils.getLogger();

    private final DirectiveRegistry directives = DirectiveRegistry.builtin();
    private final ScriptCompiler compiler = new ScriptCompiler(directives);
    private final Map<String, ScriptHandler> handlers = new LinkedHashMap<>();
    private final Map<Path, CompiledScript> scripts = new LinkedHashMap<>();

    private ScriptManager() {
        register(new com.uniyaml.script.handlers.LogHandler());
        register(new com.uniyaml.script.handlers.DebugHandler());
    }

    public void register(ScriptHandler handler) {
        ScriptHandler previous = handlers.put(handler.id(), handler);
        if (previous != null) {
            LOGGER.warn("脚本指令 '{}' 被重复注册，后者覆盖前者", handler.id());
        }
    }

    public DirectiveRegistry directives() {
        return directives;
    }

    public Path scriptsDir() {
        return FMLPaths.CONFIGDIR.get().resolve(SCRIPT_DIR);
    }

    /** 已成功编译并执行的文件，按路径排序。 */
    public List<Path> loadedFiles() {
        return List.copyOf(scripts.keySet());
    }

    /** 已注册执行器的指令 id。 */
    public Set<String> executableIds() {
        return java.util.Collections.unmodifiableSet(new LinkedHashSet<>(handlers.keySet()));
    }

    /**
     * 重新扫描并执行全部脚本。允许重复调用（{@code /uniyaml reload}）。
     *
     * <p>单个文件/指令出错不会中断整体加载，错误会收集起来返回给调用方。</p>
     */
    public ReloadResult reload(MinecraftServer server) {
        scripts.clear();

        List<Diagnostic> diagnostics = new ArrayList<>();
        Path dir = scriptsDir();

        try {
            Files.createDirectories(dir);
            writeSchemaIfMissing();
        } catch (IOException e) {
            diagnostics.add(Diagnostic.error("UY009", SourceSpan.point(dir, 1, 1),
                    "无法准备脚本目录: " + e.getMessage()));
            return new ReloadResult(scripts.size(), diagnostics);
        }

        writeExampleIfMissing(dir);

        List<Path> files;
        try (Stream<Path> walk = Files.walk(dir)) {
            files = walk
                    .filter(Files::isRegularFile)
                    .filter(ScriptManager::isYaml)
                    .sorted(Comparator.comparing(Path::toString))
                    .toList();
        } catch (IOException e) {
            diagnostics.add(Diagnostic.error("UY009", SourceSpan.point(dir, 1, 1),
                    "无法遍历脚本目录: " + e.getMessage()));
            return new ReloadResult(scripts.size(), diagnostics);
        }

        ScriptContext context = new ScriptContext(server);

        for (Path file : files) {
            CompiledScript compiled;
            try {
                compiled = compiler.compile(SourceFile.read(file));
            } catch (IOException e) {
                diagnostics.add(Diagnostic.error("UY009", SourceSpan.point(file, 1, 1),
                        "无法读取文件: " + e.getMessage()));
                continue;
            }

            diagnostics.addAll(compiled.diagnostics());

            if (compiled.hasErrors()) {
                LOGGER.warn("UniYAML: 跳过 {}（{} 处错误）", file.getFileName(), compiled.errorCount());
                continue;
            }

            scripts.put(file, compiled);

            for (Instruction instruction : compiled.instructions()) {
                ScriptHandler handler = handlers.get(instruction.directive());
                if (handler == null) {
                    diagnostics.add(Diagnostic.error("UY001", instruction.span(),
                            "没有执行器处理指令 `" + instruction.directive() + "`"));
                    continue;
                }
                try {
                    handler.run(context, instruction);
                } catch (Exception e) {
                    diagnostics.add(Diagnostic.error("UY010", instruction.span(),
                            "执行 `" + instruction.directive() + "` 失败: " + describe(e)));
                    LOGGER.error("UniYAML: 执行 {} 失败（{}）", instruction.directive(), file.getFileName(), e);
                }
            }
        }

        diagnostics.forEach(diagnostic -> LOGGER.error("UniYAML:\n{}", renderForLog(diagnostic, files)));
        LOGGER.info("UniYAML: 生效 {} 个脚本文件，{} 条诊断", scripts.size(), diagnostics.size());

        return new ReloadResult(scripts.size(), diagnostics);
    }

    /** 一次 reload 的结果。 */
    public record ReloadResult(int loaded, List<Diagnostic> diagnostics) {

        public boolean ok() {
            return diagnostics.stream().noneMatch(Diagnostic::isError);
        }

        public long errorCount() {
            return diagnostics.stream().filter(Diagnostic::isError).count();
        }
    }

    private static String renderForLog(Diagnostic diagnostic, List<Path> files) {
        return files.stream()
                .filter(file -> file.equals(diagnostic.span().file()))
                .findFirst()
                .map(file -> {
                    try {
                        return diagnostic.render(SourceFile.read(file));
                    } catch (IOException e) {
                        return diagnostic.message();
                    }
                })
                .orElse(diagnostic.span().shortLocation() + " " + diagnostic.message());
    }

    private void writeSchemaIfMissing() throws IOException {
        Path schema = FMLPaths.CONFIGDIR.get().resolve(SCHEMA_FILE);
        if (Files.exists(schema)) {
            return;
        }
        Files.createDirectories(schema.getParent());
        Files.writeString(schema, SchemaGenerator.toJson(directives), StandardCharsets.UTF_8);
        LOGGER.info("UniYAML: 已生成 JSON Schema {}", schema);
    }

    /** 首次运行时放一个可执行示例，方便确认脚本目录确实生效。 */
    private static void writeExampleIfMissing(Path dir) {
        Path example = dir.resolve("example.yaml");
        if (Files.exists(example)) {
            return;
        }
        String content = """
                # UniYAML 示例脚本
                # 修改后执行 /uniyaml reload 生效；日志里会打印 [UniYAML/example.yaml]
                # yaml-language-server: $schema=../uniyaml.schema.json
                log:
                  - "UniYAML 示例脚本已执行"
                """;
        try {
            Files.writeString(example, content, StandardCharsets.UTF_8);
        } catch (IOException e) {
            LOGGER.warn("UniYAML: 无法写入示例脚本 {}", example, e);
        }
    }

    private static boolean isYaml(Path path) {
        String name = path.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
        return name.endsWith(".yaml") || name.endsWith(".yml");
    }

    private static String describe(Throwable error) {
        String message = error.getMessage();
        return message == null ? error.getClass().getSimpleName() : message;
    }
}
