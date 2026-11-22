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

/**
 * 脚本目录的扫描、增量编译与执行。
 *
 * <p>编译交给 {@link ScriptCache} / {@link com.uniyaml.core.ScriptCompiler}
 * （不依赖 Minecraft，可离线跑），这里只负责：找文件、分发指令、汇总错误、计时。</p>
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
    private final ScriptCache cache = new ScriptCache(directives);
    private final Map<String, ScriptHandler> handlers = new LinkedHashMap<>();
    private final Map<Path, CompiledScript> scripts = new LinkedHashMap<>();

    private List<Diagnostic> lastDiagnostics = List.of();

    /** 是否已经完成过一次加载（服务端启动时会先经历一次资源重载）。 */
    private boolean loaded;

    private String contentHash = "";

    private static final java.util.concurrent.atomic.AtomicBoolean SUPPRESS_HANDLERS =
            new java.util.concurrent.atomic.AtomicBoolean();

    /** 下一次脚本重载跳过运行时指令（用于"资源重载顺带跑脚本"的场景，避免日志重复）。 */
    public static void requestHandlerSuppression() {
        SUPPRESS_HANDLERS.set(true);
    }

    /** 取出并清掉抑制标记。 */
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

    /** 已成功编译并执行的文件，按路径排序。 */
    public List<Path> loadedFiles() {
        return List.copyOf(scripts.keySet());
    }

    /** 已注册执行器的指令 id。 */
    public Set<String> executableIds() {
        return java.util.Collections.unmodifiableSet(new LinkedHashSet<>(handlers.keySet()));
    }

    public List<Diagnostic> lastDiagnostics() {
        return lastDiagnostics;
    }

    /** 重载全部脚本。 */
    public ReloadResult reload(MinecraftServer server) {
        return reload(server, null, true);
    }

    public ReloadResult reload(MinecraftServer server, Path only) {
        return reload(server, only, true);
    }

    /**
     * 重载脚本。{@code only} 非空时只重编译并执行该文件（其余文件保持已生效状态）。
     *
     * @param only        相对于脚本目录的路径；{@code null} 表示全量重载
     * @param runHandlers 是否执行运行时指令；资源重载触发的二次重载传 false，避免日志重复
     */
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

        // 加载自动生成的契约，供未内置配方类型的校验使用
        com.uniyaml.core.contract.ContractLibrary.INSTANCE
                .load(dir.getParent().resolve("contracts"));

        writeExampleIfMissing(dir);

        // 重载后让事件错误的节流表清空，新脚本的问题能立刻看到
        com.uniyaml.runtime.EventRuntime.resetThrottle();

        List<Path> targets;
        if (only == null) {
            targets = scan(dir, diagnostics);
            if (targets.isEmpty() && !diagnostics.isEmpty()) {
                lastDiagnostics = List.copyOf(diagnostics);
                return new ReloadResult(scripts.size(), lastDiagnostics, 0, 0, 0, 0, false);
            }
            cache.retainOnly(targets);
            // 全量重载：旧产物全部作废，失败的脚本不该留下上次生成的资源
            com.uniyaml.core.ScriptData.INSTANCE.clear();
            // 只有真正执行指令的那次重载才重建事件绑定；
            // 被抑制的重载（runHandlers=false）不清空，否则事件会在资源重载后静默失效
            if (runHandlers) {
                com.uniyaml.core.event.EventBindings.INSTANCE.clear();
            }
        } else {
            Path root = dir.toAbsolutePath().normalize();
            Path resolved = dir.resolve(only).toAbsolutePath().normalize();
            // 只允许重载脚本目录里的文件：`/uniyaml reload ../../x` 不能变成任意文件读取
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

        // 先收集所有目标文件的 _templates：模板可以跨文件引用
        com.uniyaml.core.template.TemplateStore templates =
                new com.uniyaml.core.template.TemplateStore();
        if (only == null) {
            // 声明 id 要跟着全量重载重建；单文件重载保留其余文件的声明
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
                // 读失败留给阶段 1 报 UY009
            }
        }
        cache.useTemplates(templates);

        ScriptContext context = new ScriptContext(server);
        long compileNanos = 0;
        long execNanos = 0;

        // 阶段 1：编译本次目标文件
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
            // 磁盘上已删除的文件不再保留
            scripts.keySet().retainAll(targets);
        }

        // 阶段 2：执行运行时指令（只执行本次重载的文件；数据类指令在阶段 3 统一处理）
        for (Path file : compiledFiles) {
            CompiledScript compiled = scripts.get(file);
            if (compiled == null || !runHandlers) {
                continue;
            }

            // 该文件重新执行前，先清掉它上次登记的事件绑定
            com.uniyaml.core.event.EventBindings.INSTANCE.removeSource(file);

            for (Instruction instruction : compiled.instructions()) {
                if (com.uniyaml.core.DatapackEmitter.DATA_DIRECTIVES.contains(instruction.directive())) {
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

        // 阶段 3：统一生成数据包内容（标签/label 需要跨文件聚合，所以每次都整体重建）
        List<Instruction> allInstructions = new ArrayList<>();
        for (CompiledScript compiled : scripts.values()) {
            allInstructions.addAll(compiled.instructions());
        }
        warnOnContentDrift(allInstructions, dir, diagnostics);

        Map<String, String> generated = com.uniyaml.core.DatapackEmitter.emit(allInstructions, diagnostics);
        // 配方批量改写：把基线配方的完整 JSON 按替换规则重写，产出覆盖文件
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
            // 服务端：直接扫 resource manager 的原始 JSON，最准确
            generated.putAll(com.uniyaml.platform.RecipePatchRunner.apply(
                    server, recipePatches, diagnostics));
        }
        com.uniyaml.core.ScriptData.INSTANCE.clearGenerated();
        generated.forEach(com.uniyaml.core.ScriptData.INSTANCE::putGenerated);

        // 配方移除条件：不进数据包，交给 RecipeRemover 在 RecipeManager 加载后执行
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

        // 拓扑例外配置 + 删除影响分析：诊断直接挂到脚本行列位置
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
            // 断言：固定谓词，检查最终生效的配方与生成资源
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
        // 内容哈希：判断这次重载是否真的改了游戏数据（决定要不要再触发一次资源重载）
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

    /** 写出内容清单：跨加载器一致性回归靠它逐字节比对。 */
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
    /** 阶段清单：文件 -> startup/data/runtime/mixed，供团队看出"改了要不要重启"。 */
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
    /** 物品/方块只能在启动期注册，重载后如果 id 集合变了，提示需要重启。 */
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

    /** 一次 reload 的结果。 */
    public record ReloadResult(int loaded, List<Diagnostic> diagnostics,
                               int recompiled, int cached, long compileMillis, long execMillis,
                               boolean contentChanged) {

        public boolean ok() {
            return diagnostics.stream().noneMatch(Diagnostic::isError);
        }

        public long errorCount() {
            return diagnostics.stream().filter(Diagnostic::isError).count();
        }

        /** 一行摘要，命令回显和日志共用。 */
        public String summary() {
            return loaded + " 个文件生效（重编译 " + recompiled + "，缓存 " + cached
                    + "）· 编译 " + compileMillis + "ms · 执行 " + execMillis + "ms"
                    + (contentChanged ? com.uniyaml.core.Docs.fmt(" · 内容已更新", " · content updated") : "");
        }
    }

    private void logDiagnostic(Diagnostic diagnostic) {
        // 警告不要用 ERROR 级别刷屏——会掩盖真正的错误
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

    private void writeSchemaIfMissing() throws IOException {
        Path schema = com.uniyaml.platform.Platforms.get().configDir().resolve(SCHEMA_FILE);
        if (Files.exists(schema)) {
            return;
        }
        Files.createDirectories(schema.getParent());
        Files.writeString(schema, SchemaGenerator.toJson(directives), StandardCharsets.UTF_8);
        LOGGER.info(com.uniyaml.core.Docs.fmt("UniYAML: 已生成 JSON Schema {}", "UniYAML: wrote JSON Schema {}"), schema);
    }

    /** 首次运行时放一个可执行示例，方便确认脚本目录确实生效。 */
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
