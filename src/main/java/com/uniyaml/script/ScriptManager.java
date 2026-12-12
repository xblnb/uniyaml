package com.uniyaml.script;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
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
import com.uniyaml.core.ScriptCache;
import com.uniyaml.core.SourceFile;
import com.uniyaml.core.SourceSpan;
import net.minecraft.server.MinecraftServer;

import org.slf4j.Logger;

/** Loads, compiles and reloads scripts. */
public final class ScriptManager {

    public static final ScriptManager INSTANCE = new ScriptManager();

    private static final String SCRIPT_DIR = "uniyaml/scripts";

    private static final String SCHEMA_FILE = "uniyaml/uniyaml.schema.json";

    private static final Logger LOGGER = LogUtils.getLogger();

    private final DirectiveRegistry directives = DirectiveRegistry.builtin();
    private final ScriptCache cache = new ScriptCache(directives);
    private final Map<String, ScriptHandler> handlers = new LinkedHashMap<>();

    /**
     * Directives whose data is consumed elsewhere (whole-workspace passes or the startup component
     * event), so no runtime handler runs for them; without this they would report "no executor".
     */
    private static final java.util.Set<String> DATA_HANDLED_DIRECTIVES =
            java.util.Set.of("structures", "structures_patch", "structures_remove", "items_patch", "blocks_patch", "entity_attributes");
    private final Map<Path, CompiledScript> scripts = new LinkedHashMap<>();

    private List<Diagnostic> lastDiagnostics = List.of();

    private boolean loaded;

    private String contentHash = "";

    private static final java.util.concurrent.atomic.AtomicBoolean SUPPRESS_HANDLERS =
            new java.util.concurrent.atomic.AtomicBoolean();

    public static void requestHandlerSuppression() {
        SUPPRESS_HANDLERS.set(true);
    }

    public static boolean consumeHandlerSuppression() {
        return SUPPRESS_HANDLERS.getAndSet(false);
    }

    public boolean isLoaded() {
        return loaded;
    }

    private ScriptManager() {
        register(new com.uniyaml.script.handlers.LogHandler());
        register(new com.uniyaml.script.handlers.DebugHandler());
        register(new com.uniyaml.script.handlers.EventsHandler());
    }

    public void register(ScriptHandler handler) {
        ScriptHandler previous = handlers.put(handler.id(), handler);
        if (previous != null) {
            LOGGER.warn(com.uniyaml.core.Docs.fmt("脚本指令 '{}' 被重复注册，后者覆盖前者", "script directive '{}' registered twice; the later one wins"), handler.id());
        }
    }

    public DirectiveRegistry directives() {
        return directives;
    }

    public Path scriptsDir() {
        return com.uniyaml.platform.Platforms.get().configDir().resolve(SCRIPT_DIR);
    }

    public List<Path> loadedFiles() {
        return List.copyOf(scripts.keySet());
    }

    public Set<String> executableIds() {
        return java.util.Collections.unmodifiableSet(new LinkedHashSet<>(handlers.keySet()));
    }

    public List<Diagnostic> lastDiagnostics() {
        return lastDiagnostics;
    }

    public ReloadResult reload(MinecraftServer server) {
        return reload(server, null, true);
    }

    public ReloadResult reload(MinecraftServer server, Path only) {
        return reload(server, only, true);
    }

    public ReloadResult reload(MinecraftServer server, Path only, boolean runHandlers) {
        List<Diagnostic> diagnostics = new ArrayList<>();
        Path dir = scriptsDir();

        try {
            Files.createDirectories(dir);
            writeSchemaIfMissing();
        } catch (IOException e) {
            diagnostics.add(Diagnostic.error("UY009", SourceSpan.point(dir, 1, 1),
                    "无法准备脚本目录: " + e.getMessage()));
            lastDiagnostics = List.copyOf(diagnostics);
            return new ReloadResult(scripts.size(), lastDiagnostics, 0, 0, 0, 0, false);
        }

        com.uniyaml.core.contract.ContractLibrary.INSTANCE
                .load(dir.getParent().resolve("contracts"));

        writeExampleIfMissing(dir);

        // Clear the event-error throttle so new script problems show up immediately.
        com.uniyaml.runtime.EventRuntime.resetThrottle();

        List<Path> targets;
        if (only == null) {
            targets = scan(dir, diagnostics);
            if (targets.isEmpty() && !diagnostics.isEmpty()) {
                lastDiagnostics = List.copyOf(diagnostics);
                return new ReloadResult(scripts.size(), lastDiagnostics, 0, 0, 0, 0, false);
            }
            cache.retainOnly(targets);
            // Full reload: drop everything old; a failing script must not leave stale output.
            com.uniyaml.core.ScriptData.INSTANCE.clear();
            // Rebuild event bindings only on the run that executes directives;
            // suppressed reloads (runHandlers=false) keep them, otherwise events silently stop.
            if (runHandlers) {
                com.uniyaml.core.event.EventBindings.INSTANCE.clear();
            }
        } else {
            Path root = dir.toAbsolutePath().normalize();
            Path resolved = dir.resolve(only).toAbsolutePath().normalize();
            // Only files inside the scripts directory may be reloaded.
            if (!resolved.startsWith(root)) {
                diagnostics.add(Diagnostic.error("UY011", SourceSpan.point(root, 1, 1),
                        "只能重载脚本目录内的文件: " + only));
                lastDiagnostics = List.copyOf(diagnostics);
                return new ReloadResult(scripts.size(), lastDiagnostics, 0, 0, 0, 0, false);
            }
            if (!Files.isRegularFile(resolved)) {
                diagnostics.add(Diagnostic.error("UY011", SourceSpan.point(resolved, 1, 1),
                        "找不到脚本文件: " + only));
                lastDiagnostics = List.copyOf(diagnostics);
                return new ReloadResult(scripts.size(), lastDiagnostics, 0, 0, 0, 0, false);
            }
            targets = List.of(resolved);
        }

        cache.resetStats();

        com.uniyaml.core.template.TemplateStore templates =
                new com.uniyaml.core.template.TemplateStore();
        if (only == null) {
            // Declared ids follow a full reload; single-file reloads keep the others.
            com.uniyaml.core.registry.DeclaredIds.INSTANCE.clear();
            com.uniyaml.core.recipe.RecipeSpans.INSTANCE.clear();
        }
        for (Path file : targets) {
            try {
                var templateRead = com.uniyaml.core.YamlReader.read(
                        com.uniyaml.core.SourceFile.read(file));
                if (templateRead.root() != null) {
                    templates.collect(templateRead.root(), diagnostics);
                    if (templateRead.root() instanceof com.uniyaml.core.YamlMap map) {
                        com.uniyaml.core.registry.DeclaredIds.INSTANCE.addFrom(map);
                    }
                }
            } catch (IOException e) {
            }
        }
        cache.useTemplates(templates);

        ScriptContext context = new ScriptContext(server);
        long compileNanos = 0;
        long execNanos = 0;

        List<Path> compiledFiles = new ArrayList<>();
        for (Path file : targets) {
            CompiledScript compiled;

            long compileStart = System.nanoTime();
            try {
                compiled = cache.compile(file);
            } catch (IOException e) {
                diagnostics.add(Diagnostic.error("UY009", SourceSpan.point(file, 1, 1),
                        "无法读取文件: " + e.getMessage()));
                compileNanos += System.nanoTime() - compileStart;
                continue;
            }
            compileNanos += System.nanoTime() - compileStart;

            diagnostics.addAll(compiled.diagnostics());

            if (compiled.hasErrors()) {
                scripts.remove(file);
                continue;
            }

            scripts.put(file, compiled);
            compiledFiles.add(file);
        }

        if (only == null) {
            scripts.keySet().retainAll(targets);
        }

        // Phase 2: run runtime directives for the reloaded files only.
        for (Path file : compiledFiles) {
            CompiledScript compiled = scripts.get(file);
            if (compiled == null || !runHandlers) {
                continue;
            }

            com.uniyaml.core.event.EventBindings.INSTANCE.removeSource(file);

            for (Instruction instruction : compiled.instructions()) {
                if (com.uniyaml.core.DatapackEmitter.DATA_DIRECTIVES.contains(instruction.directive())
                        || DATA_HANDLED_DIRECTIVES.contains(instruction.directive())) {
                    if ("entity_attributes".equals(instruction.directive())
                        && !"neoforge".equals(loaderId()) && !"forge".equals(loaderId())) {
                    diagnostics.add(Diagnostic.warning("UY177", instruction.span(),
                            com.uniyaml.core.Docs.fmt(
                                    "entity_attributes 目前只在 NeoForge/Forge 上生效，当前加载器会忽略它",
                                    "entity_attributes only applies on NeoForge/Forge; this loader ignores it")));
                }
                if ("blocks_patch".equals(instruction.directive()) && !"fabric".equals(loaderId()) && !"neoforge".equals(loaderId())) {
                        diagnostics.add(Diagnostic.warning("UY173", instruction.span(),
                                com.uniyaml.core.Docs.fmt(
                                        "blocks_patch 目前只在 Fabric/NeoForge 上生效，当前加载器会忽略它",
                                        "blocks_patch applies on Fabric/NeoForge; this loader ignores it"))
                                .withHint(com.uniyaml.core.Docs.fmt(
                                        "items_patch 可以在 NeoForge/Forge 上用",
                                        "items_patch works on NeoForge/Forge")));
                    }
                    continue;
                }

                ScriptHandler handler = handlers.get(instruction.directive());
                if (handler == null) {
                    diagnostics.add(Diagnostic.error("UY001", instruction.span(),
                            "没有执行器处理指令 `" + instruction.directive() + "`"));
                    continue;
                }

                long execStart = System.nanoTime();
                try {
                    handler.run(context, instruction);
                } catch (Exception e) {
                    diagnostics.add(Diagnostic.error("UY010", instruction.span(),
                            "执行 `" + instruction.directive() + "` 失败: " + describe(e)));
                    LOGGER.error(com.uniyaml.core.Docs.fmt("UniYAML: 执行 {} 失败（{}）", "UniYAML: running {} failed ({})"), instruction.directive(), file.getFileName(), e);
                }
                execNanos += System.nanoTime() - execStart;
            }
        }

        List<Instruction> allInstructions = new ArrayList<>();
        for (CompiledScript compiled : scripts.values()) {
            allInstructions.addAll(compiled.instructions());
        }
        warnOnContentDrift(allInstructions, dir, diagnostics);
        warnUnsupportedEvents(allInstructions, diagnostics);

        // Multiblock patterns are data for the runtime, not datapack files: build them once per
        // reload so the commands and (later) the controller block see the same definitions.
        com.uniyaml.runtime.StructureRuntime.INSTANCE.set(
                com.uniyaml.core.structure.StructureCatalog.build(allInstructions, diagnostics));

        Map<String, String> generated = com.uniyaml.core.DatapackEmitter.emit(allInstructions, diagnostics);
        validateFunctionBodies(allInstructions, server, diagnostics);
        java.util.List<com.uniyaml.core.patch.RecipePatch> recipePatches = new java.util.ArrayList<>();
        for (com.uniyaml.core.Instruction instruction : allInstructions) {
            if ("recipes_patch".equals(instruction.directive())
                    && instruction.value() instanceof java.util.List<?> list) {
                for (Object item : list) {
                    if (item instanceof com.uniyaml.core.patch.RecipePatch patch) {
                        recipePatches.add(patch);
                    }
                }
            }
        }
        com.uniyaml.core.patch.RecipePatches.INSTANCE.set(recipePatches);
        if (!recipePatches.isEmpty() && server != null) {
            generated.putAll(com.uniyaml.platform.RecipePatchRunner.apply(
                    server, recipePatches, diagnostics));
        }
        com.uniyaml.core.ScriptData.INSTANCE.clearGenerated();
        generated.forEach(com.uniyaml.core.ScriptData.INSTANCE::putGenerated);

        java.util.List<com.uniyaml.core.recipe.RecipeFilter> filters = new java.util.ArrayList<>();
        for (com.uniyaml.core.Instruction instruction : allInstructions) {
            if ("recipe_remove".equals(instruction.directive())
                    && instruction.value() instanceof java.util.List<?> list) {
                for (Object item : list) {
                    if (item instanceof com.uniyaml.core.recipe.RecipeFilter filter) {
                        filters.add(filter);
                    }
                }
            }
        }
        String previousFilterSignature = com.uniyaml.core.recipe.RecipeFilters.INSTANCE.signature();
        com.uniyaml.core.recipe.RecipeFilters.INSTANCE.set(filters);

        com.uniyaml.core.topology.TopologyConfig topology = com.uniyaml.core.topology.TopologyConfig.empty();
        com.uniyaml.core.SourceSpan topologySpan = null;
        for (com.uniyaml.core.Instruction instruction : allInstructions) {
            if ("topology".equals(instruction.directive())
                    && instruction.value() instanceof com.uniyaml.core.topology.TopologyConfig config) {
                topology = config;
            }
            if ("recipes".equals(instruction.directive()) && topologySpan == null) {
                topologySpan = instruction.span();
            }
        }
        com.uniyaml.core.topology.TopologyConfigs.INSTANCE.set(topology);

        com.uniyaml.core.topology.TopologyBaseline.INSTANCE
                .load(dir.getParent().resolve("recipes.json"));
        if (com.uniyaml.core.topology.TopologyBaseline.INSTANCE.loaded()) {
            com.uniyaml.core.SourceSpan anchor = topologySpan == null
                    ? new com.uniyaml.core.SourceSpan(dir.resolve("topology.yaml"), 1, 1, 1, 1)
                    : topologySpan;
            java.util.List<com.uniyaml.core.assertion.Assertion> assertions = new java.util.ArrayList<>();
            for (com.uniyaml.core.Instruction instruction : allInstructions) {
                if ("assert".equals(instruction.directive())
                        && instruction.value() instanceof java.util.List<?> list) {
                    for (Object item : list) {
                        if (item instanceof com.uniyaml.core.assertion.Assertion assertion) {
                            assertions.add(assertion);
                        }
                    }
                }
            }
            if (!assertions.isEmpty()) {
                var addedEntries = com.uniyaml.core.topology.RecipeGraphEntries.fromPack(generated);
                var finalEntries = com.uniyaml.core.assertion.AssertionChecker.finalEntries(
                        com.uniyaml.core.topology.TopologyBaseline.INSTANCE.entries(),
                        addedEntries, filters);
                diagnostics.addAll(com.uniyaml.core.assertion.AssertionChecker.check(
                        assertions, finalEntries, generated));
            }

            diagnostics.addAll(com.uniyaml.core.topology.TopologyAnalyzer.analyze(
                    com.uniyaml.core.topology.TopologyBaseline.INSTANCE.entries(),
                    com.uniyaml.core.topology.RecipeGraphEntries.fromPack(generated),
                    filters, anchor, topology));
        }
        // Content hash: did this reload actually change game data?
        String hash = com.uniyaml.core.ContentHash.of(generated) + "|"
                + com.uniyaml.core.recipe.RecipeFilters.INSTANCE.signature();
        boolean contentChanged = !hash.equals(contentHash);
        contentHash = hash;
        writeManifest(dir, generated);
        writePhases(dir, scripts);
        loaded = true;

        lastDiagnostics = List.copyOf(diagnostics);
        lastDiagnostics.forEach(this::logDiagnostic);

        LOGGER.info(com.uniyaml.core.Docs.fmt("UniYAML: 生效 {} 个脚本文件（重编译 {}，缓存 {}），编译 {}ms，执行 {}ms，{} 条诊断{}", "UniYAML: {} script file(s) active ({} recompiled, {} cached), compiled {}ms, ran {}ms, {} diagnostic(s){}"),
                scripts.size(), cache.misses(), cache.hits(),
                compileNanos / 1_000_000, execNanos / 1_000_000, diagnostics.size(),
                contentChanged ? "，内容已更新" : "");

        return new ReloadResult(scripts.size(), lastDiagnostics,
                cache.misses(), cache.hits(), compileNanos / 1_000_000, execNanos / 1_000_000,
                contentChanged);
    }

    private static void writeManifest(Path scriptsDir, Map<String, String> generated) {
        try {
            Path target = scriptsDir.getParent().resolve("manifest.json");
            Files.createDirectories(target.getParent());
            Files.writeString(target, com.uniyaml.core.ContentManifest.of(
                    generated, com.uniyaml.core.recipe.RecipeFilters.INSTANCE.signature()),
                    StandardCharsets.UTF_8);
        } catch (Exception e) {
            LOGGER.warn(com.uniyaml.core.Docs.fmt("UniYAML: 写出内容清单失败", "UniYAML: failed to write the content manifest"), e);
        }
    }
    private static void writePhases(Path scriptsDir, Map<Path, CompiledScript> scripts) {
        try {
            Map<String, String> phases = new java.util.TreeMap<>();
            scripts.forEach((file, compiled) -> phases.put(
                    scriptsDir.relativize(file).toString().replace('\\', '/'),
                    com.uniyaml.core.PhaseReport.classify(compiled)));
            Path target = scriptsDir.getParent().resolve("phases.json");
            Files.createDirectories(target.getParent());
            Files.writeString(target, com.uniyaml.core.PhaseReport.of(phases),
                    StandardCharsets.UTF_8);
        } catch (Exception e) {
            LOGGER.warn(com.uniyaml.core.Docs.fmt("UniYAML: 写出阶段清单失败", "UniYAML: failed to write the phase manifest"), e);
        }
    }
    /**
     * Parses every emitted {@code .mcfunction} line with the server's command dispatcher, so an
     * unknown command or a bad argument is reported with the function path and line instead of
     * failing silently at runtime. This is the one static check a command body can have.
     */
    private static void validateFunctionBodies(List<Instruction> instructions,
                                               MinecraftServer server,
                                               List<Diagnostic> diagnostics) {
        if (server == null) {
            return;
        }
        var dispatcher = server.getCommands().getDispatcher();
        var source = server.createCommandSourceStack();
        for (Instruction instruction : instructions) {
            if (!"datapack".equals(instruction.directive())
                    || !(instruction.value() instanceof Map<?, ?> files)) {
                continue;
            }
            for (var entry : files.entrySet()) {
                String path = String.valueOf(entry.getKey());
                if (!path.endsWith(".mcfunction")) {
                    continue;
                }
                String[] lines = String.valueOf(entry.getValue()).split("\n", -1);
                for (int i = 0; i < lines.length; i++) {
                    String line = lines[i].trim();
                    if (line.isEmpty() || line.startsWith("#")) {
                        continue;
                    }
                    try {
                        dispatcher.parse(line, source);
                    } catch (Exception e) {
                        diagnostics.add(Diagnostic.warning("UY160", instruction.span(),
                                        com.uniyaml.core.Docs.fmt("函数里的命令无法解析：", "A function command does not parse: ")
                                                + path + com.uniyaml.core.Docs.fmt(" 第 ", " line ") + (i + 1)
                                                + com.uniyaml.core.Docs.fmt(" 行 `", " `") + line + "`")
                                .withHint(com.uniyaml.core.Docs.fmt("命令名或参数写错了：", "Wrong command or argument: ")
                                        + e.getMessage()));
                    }
                }
            }
        }
    }

    /**
     * Warns when a script subscribes to an event the current loader does not dispatch. Without this
     * the binding would silently never fire, which is the worst failure mode for a data language.
     */
    private static void warnUnsupportedEvents(List<Instruction> instructions,
                                              List<Diagnostic> diagnostics) {
        String loader;
        try {
            loader = com.uniyaml.platform.Platforms.get().loaderId();
        } catch (Throwable ignored) {
            return;
        }
        for (Instruction instruction : instructions) {
            if (!"on".equals(instruction.directive())
                    || !(instruction.value() instanceof List<?> bindings)) {
                continue;
            }
            for (Object value : bindings) {
                if (!(value instanceof com.uniyaml.core.event.EventBinding binding)) {
                    continue;
                }
                var spec = com.uniyaml.core.event.EventRegistry.get(binding.eventId());
                if (spec.isEmpty() || spec.get().supports(loader)) {
                    continue;
                }
                diagnostics.add(Diagnostic.warning("UY161", binding.span(),
                                com.uniyaml.core.Docs.fmt("事件 `", "Event `") + binding.eventId()
                                        + com.uniyaml.core.Docs.fmt("` 在 ", "` is not dispatched on ")
                                        + loader + com.uniyaml.core.Docs.fmt(" 上不会触发（支持: ",
                                        "` (supported by: ")
                                        + String.join(", ", spec.get().loaders()) + "）")
                        .withHint(com.uniyaml.core.Docs.fmt(
                                "换一个支持的加载器，或用 run_command / run_function 触发",
                                "Use a supported loader, or trigger it with run_command / run_function")));
            }
        }
    }

    private static String loaderId() {
        try {
            return com.uniyaml.platform.Platforms.get().loaderId();
        } catch (Throwable ignored) {
            return "unknown";
        }
    }

    private static void warnOnContentDrift(List<Instruction> instructions, Path dir, List<Diagnostic> diagnostics) {
        Set<String> items = new LinkedHashSet<>();
        Set<String> blocks = new LinkedHashSet<>();
        Set<String> worldgen = new LinkedHashSet<>();

        for (Instruction instruction : instructions) {
            if (instruction.directive().equals("worldgen")
                    && instruction.value() instanceof List<?> features) {
                for (Object value : features) {
                    if (value instanceof com.uniyaml.core.worldgen.WorldgenFeature feature) {
                        worldgen.add(feature.id());
                    }
                }
                continue;
            }
            if (!(instruction.value() instanceof Map<?, ?> values)) {
                continue;
            }
            if (instruction.directive().equals("items")) {
                values.values().forEach(value -> {
                    if (value instanceof com.uniyaml.core.content.ItemDef def) {
                        items.add(def.id());
                    }
                });
            } else if (instruction.directive().equals("blocks")) {
                values.values().forEach(value -> {
                    if (value instanceof com.uniyaml.core.content.BlockDef def) {
                        blocks.add(def.id());
                    }
                });
            }
        }

        var startup = com.uniyaml.script.StartupContent.get();
        if (!items.equals(new LinkedHashSet<>(startup.items().keySet()))
                || !blocks.equals(new LinkedHashSet<>(startup.blocks().keySet()))) {
            diagnostics.add(Diagnostic.warning("UY029", SourceSpan.point(dir, 1, 1),
                            "物品/方块定义与启动时不一致，需要重启游戏才能生效")
                    .withHint(com.uniyaml.core.Docs.fmt("/uniyaml reload 只重载数据包内容（配方、标签、模型等），不重新注册物品", "/uniyaml reload only reloads datapack content (recipes, tags, models, ...), it does not re-register items")));
        }
        if (!worldgen.equals(new LinkedHashSet<>(startup.worldgenIds()))) {
            diagnostics.add(Diagnostic.warning("UY064", SourceSpan.point(dir, 1, 1),
                            com.uniyaml.core.Docs.fmt("世界生成定义与启动时不一致，需要重启服务器才生效", "worldgen definitions differ from startup; restart the server to apply"))
                    .withHint(com.uniyaml.core.Docs.fmt("世界生成注册表在服务器构造前就读完了，/reload 不会重读；", "the worldgen registry is read before the server is built; /reload will not re-read it; ")
                            + "重启后也只影响尚未生成的区块"));
        }
    }

/** Loads, compiles and reloads scripts. */
    public record ReloadResult(int loaded, List<Diagnostic> diagnostics,
                               int recompiled, int cached, long compileMillis, long execMillis,
                               boolean contentChanged) {

        public boolean ok() {
            return diagnostics.stream().noneMatch(Diagnostic::isError);
        }

        public long errorCount() {
            return diagnostics.stream().filter(Diagnostic::isError).count();
        }

        public String summary() {
            return loaded + " 个文件生效（重编译 " + recompiled + "，缓存 " + cached
                    + "）· 编译 " + compileMillis + "ms · 执行 " + execMillis + "ms"
                    + (contentChanged ? com.uniyaml.core.Docs.fmt(" · 内容已更新", " · content updated") : "");
        }
    }

    private void logDiagnostic(Diagnostic diagnostic) {
        // Warnings must not flood at ERROR level; that hides real errors.
        if (diagnostic.isError()) {
            LOGGER.error("UniYAML: {}\n{}", diagnostic.code(), render(diagnostic));
        } else {
            LOGGER.warn("UniYAML: {}\n{}", diagnostic.code(), render(diagnostic));
        }
    }

    private String render(Diagnostic diagnostic) {
        try {
            return diagnostic.render(SourceFile.read(diagnostic.span().file()));
        } catch (IOException e) {
            return diagnostic.span().shortLocation() + " " + diagnostic.message();
        }
    }

    private List<Path> scan(Path dir, List<Diagnostic> diagnostics) {
        try (Stream<Path> walk = Files.walk(dir)) {
            return walk
                    .filter(Files::isRegularFile)
                    .filter(ScriptManager::isYaml)
                    .sorted(Comparator.comparing(Path::toString))
                    .toList();
        } catch (IOException e) {
            diagnostics.add(Diagnostic.error("UY009", SourceSpan.point(dir, 1, 1),
                    "无法遍历脚本目录: " + e.getMessage()));
            return List.of();
        }
    }

    /**
     * Writes the JSON Schema when it is missing or stale. Regenerating on change is what makes new
     * directives and fields appear in the editor without asking the user to delete the file.
     */
    private void writeSchemaIfMissing() throws IOException {
        Path schema = com.uniyaml.platform.Platforms.get().configDir().resolve(SCHEMA_FILE);
        String generated = SchemaGenerator.toJson(directives);
        if (Files.exists(schema)
                && generated.equals(Files.readString(schema, StandardCharsets.UTF_8))) {
            return;
        }
        Files.createDirectories(schema.getParent());
        Files.writeString(schema, generated, StandardCharsets.UTF_8);
        LOGGER.info(com.uniyaml.core.Docs.fmt(
                "UniYAML: 已更新 JSON Schema {}", "UniYAML: updated JSON Schema {}"), schema);
    }

    private static void writeExampleIfMissing(Path dir) {
        Path example = dir.resolve(com.uniyaml.core.ExampleScript.FILE_NAME);
        if (Files.exists(example)) {
            return;
        }
        try {
            Files.writeString(example, com.uniyaml.core.ExampleScript.content(), StandardCharsets.UTF_8);
            LOGGER.info(com.uniyaml.core.Docs.fmt("UniYAML: 首次运行已生成示例脚本 {}（改 count 后执行 /uniyaml reload）", "UniYAML: wrote the example script {} (edit count, then run /uniyaml reload)"), example);
        } catch (IOException e) {
            LOGGER.warn(com.uniyaml.core.Docs.fmt("UniYAML: 无法写入示例脚本 {}", "UniYAML: cannot write the example script {}"), example, e);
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
