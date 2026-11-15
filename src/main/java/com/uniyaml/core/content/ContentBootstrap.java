package com.uniyaml.core.content;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

import com.uniyaml.core.CompiledScript;
import com.uniyaml.core.Diagnostic;
import com.uniyaml.core.DirectiveRegistry;
import com.uniyaml.core.Instruction;
import com.uniyaml.core.ScriptCompiler;
import com.uniyaml.core.SourceFile;

/**
 * 启动期内容加载。
 *
 * <p>注册（物品/方块）只能发生在模组构造期，而服务端启动晚得多，所以启动时要先把脚本
 * 编译一遍，只取 {@code items}/{@code blocks} 这两类指令。之后服务端启动时的重载
 * 不会重新注册——改了内容定义需要重启，这一点会对比 id 并给出提示。</p>
 */
public final class ContentBootstrap {

    private ContentBootstrap() {
    }

    public record Content(Map<String, ItemDef> items, Map<String, BlockDef> blocks,
                          List<com.uniyaml.core.worldgen.WorldgenFeature> worldgen,
                          List<Diagnostic> diagnostics) {

        public List<String> itemIds() {
            return List.copyOf(items.keySet());
        }

        public List<String> blockIds() {
            return List.copyOf(blocks.keySet());
        }

        public List<String> worldgenIds() {
            return worldgen.stream().map(com.uniyaml.core.worldgen.WorldgenFeature::id).toList();
        }

        public boolean hasErrors() {
            return diagnostics.stream().anyMatch(Diagnostic::isError);
        }
    }

    public static Content load(Path scriptsDir) {
        Map<String, ItemDef> items = new LinkedHashMap<>();
        Map<String, BlockDef> blocks = new LinkedHashMap<>();
        List<com.uniyaml.core.worldgen.WorldgenFeature> worldgen = new ArrayList<>();
        List<Diagnostic> diagnostics = new ArrayList<>();

        if (!Files.isDirectory(scriptsDir)) {
            return new Content(items, blocks, worldgen, diagnostics);
        }

        // 模板可以跨文件引用：先收集所有文件的 _templates，再编译
        List<Path> files;
        try (Stream<Path> walk = Files.walk(scriptsDir)) {
            files = walk.filter(Files::isRegularFile)
                    .filter(ContentBootstrap::isYaml)
                    .sorted(Comparator.comparing(Path::toString))
                    .toList();
        } catch (IOException e) {
            diagnostics.add(Diagnostic.error("UY009", com.uniyaml.core.SourceSpan.point(scriptsDir, 1, 1),
                    "无法遍历脚本目录: " + e.getMessage()));
            return new Content(items, blocks, worldgen, diagnostics);
        }

        com.uniyaml.core.template.TemplateStore templates =
                new com.uniyaml.core.template.TemplateStore();
        for (Path file : files) {
            try {
                var read = com.uniyaml.core.YamlReader.read(SourceFile.read(file));
                if (read.root() != null) {
                    templates.collect(read.root(), diagnostics);
                }
            } catch (IOException e) {
                // 编译阶段会报 UY009
            }
        }

        ScriptCompiler compiler = new ScriptCompiler(DirectiveRegistry.builtin())
                .withTemplates(templates);

        for (Path file : files) {
            CompiledScript compiled;
            try {
                compiled = compiler.compile(SourceFile.read(file));
            } catch (IOException e) {
                diagnostics.add(Diagnostic.error("UY009", com.uniyaml.core.SourceSpan.point(file, 1, 1),
                        "无法读取文件: " + e.getMessage()));
                continue;
            }

            // 启动期只报"注册内容"的错误：配方/标签的错误在服务端重载时统一报，
            // 否则玩家会看到一条不属于启动期的 "启动期脚本错误"。
            addStartupDiagnostics(compiled, diagnostics);
            if (compiled.hasErrors()) {
                continue;
            }

            for (Instruction instruction : compiled.instructions()) {
                collect(instruction, items, blocks, worldgen, diagnostics);
            }
        }

        // worldgen 必须在模组构造期就进虚拟数据包：世界生成注册表在服务器对象
        // 构造之前（WorldLoader.load）就读取完了，/reload 不会重读。
        publishWorldgen(worldgen);

        return new Content(items, blocks, worldgen, diagnostics);
    }

    /** 只保留落在 items / blocks / worldgen 指令块内的诊断。 */
    private static void addStartupDiagnostics(CompiledScript compiled, List<Diagnostic> diagnostics) {
        List<com.uniyaml.core.SourceSpan> startupSpans = new java.util.ArrayList<>();
        for (Instruction instruction : compiled.instructions()) {
            if (instruction.directive().equals("items")
                    || instruction.directive().equals("blocks")
                    || instruction.directive().equals("worldgen")) {
                startupSpans.add(instruction.span());
            }
        }
        if (startupSpans.isEmpty()) {
            return;
        }
        for (Diagnostic diagnostic : compiled.diagnostics()) {
            com.uniyaml.core.SourceSpan span = diagnostic.span();
            boolean inside = startupSpans.stream().anyMatch(startup ->
                    startup.file().equals(span.file())
                            && span.startLine() >= startup.startLine()
                            && span.endLine() <= startup.endLine());
            if (inside) {
                diagnostics.add(diagnostic);
            }
        }
    }

    /** 把启动期世界生成文件放进 {@link com.uniyaml.core.ScriptData}，供数据包读取。 */
    private static void publishWorldgen(List<com.uniyaml.core.worldgen.WorldgenFeature> worldgen) {
        for (com.uniyaml.core.worldgen.WorldgenFeature feature : worldgen) {
            feature.files().forEach(com.uniyaml.core.ScriptData.INSTANCE::putGenerated);
        }
    }

    private static void collect(Instruction instruction, Map<String, ItemDef> items,
                                Map<String, BlockDef> blocks,
                                List<com.uniyaml.core.worldgen.WorldgenFeature> worldgen,
                                List<Diagnostic> diagnostics) {
        if (instruction.directive().equals("worldgen")) {
            if (instruction.value() instanceof List<?> features) {
                for (Object value : features) {
                    if (value instanceof com.uniyaml.core.worldgen.WorldgenFeature feature) {
                        boolean seen = worldgen.stream().anyMatch(existing -> existing.id().equals(feature.id()));
                        if (!seen) {
                            worldgen.add(feature);
                        }
                    }
                }
            }
            return;
        }

        if (!(instruction.value() instanceof Map<?, ?> values)) {
            return;
        }

        if (instruction.directive().equals("items")) {
            for (Object value : values.values()) {
                if (value instanceof ItemDef def) {
                    ItemDef previous = items.putIfAbsent(def.id(), def);
                    if (previous != null) {
                        diagnostics.add(duplicate("物品", def, previous));
                    }
                }
            }
        } else if (instruction.directive().equals("blocks")) {
            for (Object value : values.values()) {
                if (value instanceof BlockDef def) {
                    BlockDef previous = blocks.putIfAbsent(def.id(), def);
                    if (previous != null) {
                        diagnostics.add(Diagnostic.warning("UY028", def.span(),
                                        "方块 `" + def.id() + "` 被重复定义，后一个被忽略")
                                .withHint("第一次定义在 " + previous.span().shortLocation()));
                    }
                }
            }
        }
    }

    private static Diagnostic duplicate(String kind, ItemDef def, ItemDef previous) {
        return Diagnostic.warning("UY028", def.span(), kind + " `" + def.id() + "` 被重复定义，后一个被忽略")
                .withHint("第一次定义在 " + previous.span().shortLocation());
    }

    /** 只保留本模组命名空间的内容：别的命名空间要由对应模组自己注册。 */
    public static String localPath(String id, String namespace) {
        return id.startsWith(namespace + ":") ? id.substring(namespace.length() + 1) : null;
    }

    static String normalize(String value) {
        return value.toLowerCase(Locale.ROOT);
    }

    private static boolean isYaml(Path path) {
        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
        return name.endsWith(".yaml") || name.endsWith(".yml");
    }
}
