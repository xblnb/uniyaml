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

/** Reads items/blocks before registry freeze. */
public final class ContentBootstrap {

    private ContentBootstrap() {
    }

    public record Content(Map<String, ItemDef> items, Map<String, BlockDef> blocks,
                          List<com.uniyaml.core.worldgen.WorldgenFeature> worldgen,
                          List<Diagnostic> diagnostics) {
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

            // Startup only reports registry errors; recipe/tag errors are reported on server reload,
            // otherwise players see a startup error that does not belong to startup.
            addStartupDiagnostics(compiled, diagnostics);
            if (compiled.hasErrors()) {
                continue;
            }

            for (Instruction instruction : compiled.instructions()) {
                collect(instruction, items, blocks, worldgen, diagnostics);
            }
        }

        // Worldgen must be in the virtual pack at construction time: the registry is read
        publishWorldgen(worldgen);

        return new Content(items, blocks, worldgen, diagnostics);
    }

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
