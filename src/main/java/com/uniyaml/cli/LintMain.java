package com.uniyaml.cli;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import com.uniyaml.core.McVersion;

import com.uniyaml.core.CompiledScript;
import com.uniyaml.core.DirectiveRegistry;
import com.uniyaml.core.SchemaGenerator;
import com.uniyaml.core.ScriptCache;
import com.uniyaml.core.ScriptCompiler;
import com.uniyaml.core.SourceFile;

/**
 * Offline lint: validate scripts without starting the game.
 *
 * <pre>
 * java -cp uniyaml-core.jar:snakeyaml.jar com.uniyaml.cli.LintMain [options] [paths...]
 *
 *   --schema   print the JSON Schema
 *   --cache    incremental-compile self test: cold/warm/mtime/content rounds
 * </pre>
 */
public final class LintMain {

    private LintMain() {
    }

    public static void main(String[] args) throws IOException {
        PrintStream out = new PrintStream(System.out, true, StandardCharsets.UTF_8);
        List<String> targets = new ArrayList<>();
        boolean schemaOnly = false;
        boolean cacheCheck = false;
        boolean packCheck = false;
        boolean contentCheck = false;
        boolean eventsCheck = false;
        boolean filtersCheck = false;
        boolean varsCheck = false;
        boolean manifestCheck = false;
        Path contractsDir = null;
        Path registryFile = null;
        boolean refsCheck = false;
        Path analyzeFile = null;
        Path removalsDir = null;
        boolean analyzeCheck = false;
        Path recipesFile = null;
        boolean topologyCheck = false;
        boolean templatesCheck = false;
        boolean assertCheck = false;
        boolean generateCheck = false;
        boolean patchCheck = false;
        boolean tagsCheck = false;
        boolean blocksCheck = false;
        boolean lootCheck = false;
        boolean worldgenCheck = false;
    boolean structureCheck = false;
    boolean functionCheck = false;
    boolean itemsPatchCheck = false;
    boolean eventsMatrixCheck = false;
        boolean diagCheck = false;
        boolean apiCheck = false;
        boolean itemsCheck = false;
        boolean yamlCheck = false;
        boolean phaseCheck = false;
        boolean phasesReport = false;
        boolean probeCheck = false;
        boolean contractsCheck = false;
        boolean contractsReport = false;
        boolean versionCheck = false;
        boolean safetyCheck = false;
        Path scanDir = null;
        Path scanOut = null;
        Path vanillaJar = null;
        com.uniyaml.core.McVersion targetVersion = null;
        boolean conformanceCheck = false;
        boolean conformanceWrite = false;
        Path emitDir = null;
        Path packDir = null;
        Path scaffoldDir = null;
        Path templatesDir = null;
        boolean advancementCheck = false;
        Path normalizeIn = null;
        Path normalizeOut = null;

        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            switch (arg) {
                case "--schema" -> schemaOnly = true;
                case "--cache" -> cacheCheck = true;
                case "--pack-check" -> packCheck = true;
                case "--content" -> contentCheck = true;
                case "--events" -> eventsCheck = true;
                case "--filters" -> filtersCheck = true;
                case "--vars" -> varsCheck = true;
                case "--manifest" -> manifestCheck = true;
                case "--refs" -> refsCheck = true;
                case "--analyze-check" -> analyzeCheck = true;
                case "--topology-check" -> topologyCheck = true;
                case "--templates-check" -> templatesCheck = true;
                case "--assert-check" -> assertCheck = true;
                case "--generate-check" -> generateCheck = true;
                case "--patch-check" -> patchCheck = true;
                case "--tags-check" -> tagsCheck = true;
                case "--blocks-check" -> blocksCheck = true;
                case "--loot-check" -> lootCheck = true;
                case "--advancement-check" -> advancementCheck = true;
                case "--worldgen-check" -> worldgenCheck = true;
                case "--structure-check" -> structureCheck = true;
                case "--function-check" -> functionCheck = true;
                case "--items-patch-check" -> itemsPatchCheck = true;
                case "--events-matrix-check" -> eventsMatrixCheck = true;
                case "--diag-check" -> diagCheck = true;
                case "--api-check" -> apiCheck = true;
                case "--items-check" -> itemsCheck = true;
                case "--yaml12-check" -> yamlCheck = true;
                case "--phase-check" -> phaseCheck = true;
                case "--phases" -> phasesReport = true;
                case "--recipes" -> {
                    if (i + 1 >= args.length) {
                        System.err.println(com.uniyaml.core.Docs.fmt("--recipes 需要一个 recipes.json", "--recipes needs a recipes.json"));
                        return;
                    }
                    recipesFile = Path.of(args[++i]);
                }
                case "--analyze" -> {
                    if (i + 1 >= args.length) {
                        System.err.println(com.uniyaml.core.Docs.fmt("--analyze 需要一个 recipes.json", "--analyze needs a recipes.json"));
                        return;
                    }
                    analyzeFile = Path.of(args[++i]);
                }
                case "--removals" -> {
                    if (i + 1 >= args.length) {
                        System.err.println(com.uniyaml.core.Docs.fmt("--removals 需要一个脚本目录", "--removals needs a scripts directory"));
                        return;
                    }
                    removalsDir = Path.of(args[++i]);
                }
                case "--registry" -> {
                    if (i + 1 >= args.length) {
                        System.err.println(com.uniyaml.core.Docs.fmt("--registry 需要一个快照文件", "--registry needs a snapshot file"));
                        return;
                    }
                    registryFile = Path.of(args[++i]);
                }
                case "--contracts-dir" -> {
                    if (i + 1 >= args.length) {
                        System.err.println(com.uniyaml.core.Docs.fmt("--contracts-dir 需要一个目录", "--contracts-dir needs a directory"));
                        return;
                    }
                    contractsDir = Path.of(args[++i]);
                }
                case "--probe" -> probeCheck = true;
                case "--target" -> {
                    if (i + 1 >= args.length) {
                        System.err.println(com.uniyaml.core.Docs.fmt("--target 需要版本号，例如 1.20.1", "--target needs a version, e.g. 1.20.1"));
                        return;
                    }
                    targetVersion = McVersion.of(args[++i]);
                    if (targetVersion == null) {
                        System.err.println(com.uniyaml.core.Docs.fmt("未知目标版本: ", "Unknown target version: ") + args[i]
                                + com.uniyaml.core.Docs.fmt("（支持 1.20.1 / 1.21.1）", " (supported: 1.20.1 / 1.21.1)"));
                        return;
                    }
                }
                case "--version-check" -> versionCheck = true;
                case "--safety-check" -> safetyCheck = true;
                case "--scan" -> {
                    if (i + 1 >= args.length) {
                        System.err.println(com.uniyaml.core.Docs.fmt("--scan 需要实例目录（包含 mods/ 与 versions/）", "--scan needs an instance directory (with mods/ and versions/)"));
                        return;
                    }
                    scanDir = Path.of(args[++i]);
                }
                case "--scan-out" -> {
                    if (i + 1 >= args.length) {
                        System.err.println(com.uniyaml.core.Docs.fmt("--scan-out 需要一个输出目录", "--scan-out needs an output directory"));
                        return;
                    }
                    scanOut = Path.of(args[++i]);
                }
                case "--vanilla" -> {
                    if (i + 1 >= args.length) {
                        System.err.println(com.uniyaml.core.Docs.fmt("--vanilla 需要原版 jar 路径", "--vanilla needs the vanilla jar path"));
                        return;
                    }
                    vanillaJar = Path.of(args[++i]);
                }
                case "--contracts" -> contractsCheck = true;
                case "--contracts-report" -> contractsReport = true;
                case "--conformance" -> conformanceCheck = true;
                case "--conformance-write" -> conformanceWrite = true;
                case "--normalize" -> {
                    if (i + 1 >= args.length) {
                        System.err.println(com.uniyaml.core.Docs.fmt("--normalize 需要一个输入文件", "--normalize needs an input file"));
                        return;
                    }
                    normalizeIn = Path.of(args[++i]);
                }
                case "--out" -> {
                    if (i + 1 >= args.length) {
                        System.err.println(com.uniyaml.core.Docs.fmt("--out 需要一个输出文件", "--out needs an output file"));
                        return;
                    }
                    normalizeOut = Path.of(args[++i]);
                }
                case "--emit" -> {
                    if (i + 1 >= args.length) {
                        System.err.println(com.uniyaml.core.Docs.fmt("--emit 需要一个输出目录参数", "--emit needs an output directory"));
                        return;
                    }
                    emitDir = Path.of(args[++i]);
                }
                case "--pack" -> {
                    if (i + 1 >= args.length) {
                        System.err.println(com.uniyaml.core.Docs.fmt("--pack 需要一个输出目录参数", "--pack needs an output directory"));
                        return;
                    }
                    packDir = Path.of(args[++i]);
                }
                case "--scaffold" -> {
                    if (i + 1 >= args.length) {
                        System.err.println(com.uniyaml.core.Docs.fmt("--scaffold 需要一个脚本目录参数", "--scaffold needs a scripts directory"));
                        return;
                    }
                    scaffoldDir = Path.of(args[++i]);
                }
                case "--recipe-templates" -> {
                    if (i + 1 >= args.length) {
                        System.err.println(com.uniyaml.core.Docs.fmt("--recipe-templates 需要一个输出目录参数", "--recipe-templates needs an output directory"));
                        return;
                    }
                    templatesDir = Path.of(args[++i]);
                }
                default -> {
                    if (!arg.isBlank()) {
                        targets.add(arg);
                    }
                }
            }
        }

        DirectiveRegistry registry = DirectiveRegistry.builtin();

        // Offline lint may run on a machine without the game installed.
        if (targetVersion != null) {
            McVersion.current(targetVersion);
        }

        // Reuse the instance snapshot so offline lint and in-game reload see the same input,
        Path autoDir = autoConfigDir(targets);
        if (autoDir != null) {
            if (registryFile == null) {
                Path candidate = autoDir.resolve("registry.json");
                if (Files.isRegularFile(candidate)) {
                    registryFile = candidate;
                }
            }
            if (recipesFile == null) {
                Path candidate = autoDir.resolve("recipes.json");
                if (Files.isRegularFile(candidate)) {
                    recipesFile = candidate;
                }
            }
            if (contractsDir == null) {
                Path candidate = autoDir.resolve("contracts");
                if (Files.isDirectory(candidate)) {
                    contractsDir = candidate;
                }
            }
        }

        if (schemaOnly) {
            out.println(SchemaGenerator.toJson(registry));
            return;
        }

        if (scaffoldDir != null) {
            runScaffold(scaffoldDir, out);
            return;
        }

        if (probeCheck) {
            runProbeCheck(out);
            return;
        }

        if (versionCheck) {
            runVersionCheck(out);
            return;
        }

        if (safetyCheck) {
            runSafetyCheck(out);
            return;
        }

        if (scanDir != null) {
            runScan(scanDir, vanillaJar, scanOut, out);
            return;
        }

        if (contractsCheck) {
            Path dir = targets.isEmpty() ? Path.of("examples", "contracts") : Path.of(targets.get(0));
            runContractsCheck(dir, out);
            return;
        }

        if (contractsReport) {
            Path dir = contractsDir != null ? contractsDir : Path.of("config", "uniyaml", "contracts");
            runContractsReport(dir, out);
            return;
        }

        if (normalizeIn != null) {
            runNormalize(normalizeIn, normalizeOut, out);
            return;
        }

        if (conformanceCheck || conformanceWrite) {
            Path root = targets.isEmpty() ? Path.of("spec", "conformance") : Path.of(targets.get(0));
            runConformance(root, out, conformanceWrite);
            return;
        }

        if (registryFile != null) {
            com.uniyaml.core.registry.RegistrySnapshot.INSTANCE.load(registryFile);
            out.printf(com.uniyaml.core.Docs.fmt("已加载注册表快照：%d 个条目%n", "Loaded registry snapshot: %d entries%n"),
                    com.uniyaml.core.registry.RegistrySnapshot.INSTANCE.size());
            Path universe = registryFile.getParent() == null ? null
                    : registryFile.getParent().resolve("universe.json");
            if (universe != null && Files.isRegularFile(universe)) {
                com.uniyaml.core.registry.UniverseSnapshot.INSTANCE.load(universe);
            }
            Path clientAssets = registryFile.getParent() == null ? null
                    : registryFile.getParent().resolve("client.json");
            if (clientAssets != null && Files.isRegularFile(clientAssets)) {
                com.uniyaml.core.registry.ClientAssetsSnapshot.INSTANCE.load(clientAssets);
            }
        }

        if (contractsDir != null) {
            com.uniyaml.core.contract.ContractLibrary.INSTANCE.load(contractsDir);
            out.printf(com.uniyaml.core.Docs.fmt("已加载契约库：%d 个类型（%d 个文件，跳过 %d）%n", "Loaded contract library: %d types (%d files, skipped %d)%n"),
                    com.uniyaml.core.contract.ContractLibrary.INSTANCE.typeCount(),
                    com.uniyaml.core.contract.ContractLibrary.INSTANCE.fileCount(),
                    com.uniyaml.core.contract.ContractLibrary.INSTANCE.skippedFiles());
        }

        if (templatesDir != null) {
            Path baseline = contractsDir != null && contractsDir.getParent() != null
                    ? contractsDir.getParent().resolve("recipes.json") : null;
            if (baseline != null && Files.isRegularFile(baseline)
                    && !com.uniyaml.core.topology.TopologyBaseline.INSTANCE.loaded()) {
                com.uniyaml.core.topology.TopologyBaseline.INSTANCE.load(baseline);
            }
            runRecipeTemplates(templatesDir, out);
            return;
        }

        if (phasesReport) {
            runPhases(collect(targets), out);
            return;
        }

        if (phaseCheck) {
            runPhaseCheck(out);
            return;
        }

        if (yamlCheck) {
            runYamlCheck(out);
            return;
        }

        if (itemsCheck) {
            runItemsCheck(out);
            return;
        }

        if (apiCheck) {
            runApiCheck(out);
            return;
        }

        if (blocksCheck) {
            runBlocksCheck(out);
            return;
        }

        if (lootCheck) {
            runLootCheck(out);
            return;
        }

        if (advancementCheck) {
            runAdvancementCheck(out);
            return;
        }

        if (worldgenCheck) {
            runWorldgenCheck(out);
            return;
        }

        if (structureCheck) {
            runStructureCheck(out);
            return;
        }

        if (functionCheck) {
            runFunctionCheck(out);
            return;
        }

        if (patchCheck) {
            runPatchCheck(out);
            return;
        }

        if (itemsPatchCheck) {
            runItemsPatchCheck(out);
            return;
        }

        if (eventsMatrixCheck) {
            runEventsMatrixCheck(out);
            return;
        }

        if (diagCheck) {
            runDiagCheck(out);
            return;
        }

        if (tagsCheck) {
            runTagsCheck(out);
            return;
        }

        if (generateCheck) {
            runGenerateCheck(out);
            return;
        }

        if (assertCheck) {
            runAssertCheck(out);
            return;
        }

        if (templatesCheck) {
            runTemplatesCheck(out);
            return;
        }

        if (topologyCheck) {
            runTopologyCheck(out);
            return;
        }

        if (analyzeCheck) {
            runAnalyzeCheck(out);
            return;
        }

        if (analyzeFile != null) {
            runAnalyze(analyzeFile, removalsDir, out);
            return;
        }
        boolean defaultTargets = targets.isEmpty();
        if (targets.isEmpty()) {
            boolean checkMode = cacheCheck || eventsCheck || filtersCheck || varsCheck || contentCheck || refsCheck
                    || manifestCheck;
            targets.add(checkMode
                    ? Path.of("examples", "scripts").toString()
                    : Path.of("config", "uniyaml", "scripts").toString());
        }

        List<Path> files = collect(targets);
        if (files.isEmpty()) {
            out.println(com.uniyaml.core.Docs.fmt("没有找到任何 .yaml / .yml 脚本（查找路径: ", "No .yaml / .yml scripts found (search path: ") + String.join(", ", targets) + "）");
            return;
        }

        if (cacheCheck) {
            runCacheCheck(registry, files, out);
            return;
        }

        if (contentCheck) {
            runContentCheck(targets, out);
            return;
        }

        List<Path> filesForTemplates = collect(targets);
        var templateStore = new com.uniyaml.core.template.TemplateStore();
        var templateDiagnostics = new ArrayList<com.uniyaml.core.Diagnostic>();
        com.uniyaml.core.registry.DeclaredIds.INSTANCE.clear();
        for (Path file : filesForTemplates) {
            try {
                var templateRead = com.uniyaml.core.YamlReader.read(
                        com.uniyaml.core.SourceFile.read(file));
                if (templateRead.root() != null) {
                    templateStore.collect(templateRead.root(), templateDiagnostics);
                    if (templateRead.root() instanceof com.uniyaml.core.YamlMap map) {
                        com.uniyaml.core.registry.DeclaredIds.INSTANCE.addFrom(map);
                    }
                }
            } catch (IOException e) {
            }
        }

        ScriptCompiler compiler = new ScriptCompiler(registry).withTemplates(templateStore);
        com.uniyaml.core.recipe.RecipeSpans.INSTANCE.clear();
        int errors = 0;
        int warnings = 0;
        int failedFiles = 0;
        long started = System.nanoTime();

        List<com.uniyaml.core.Instruction> collected = new ArrayList<>();
        List<com.uniyaml.core.Diagnostic> emitDiagnostics = new ArrayList<>();
        List<com.uniyaml.core.event.EventBinding> bindings = new ArrayList<>();

        for (Path file : files) {
            CompiledScript compiled;
            try {
                compiled = compiler.compile(SourceFile.read(file));
            } catch (IOException e) {
                out.println(com.uniyaml.core.Docs.fmt("error[UY009]: 无法读取 ", "error[UY009]: cannot read ") + file + ": " + e.getMessage());
                errors++;
                failedFiles++;
                continue;
            }

            if ((emitDir != null || packDir != null || packCheck || filtersCheck || manifestCheck || recipesFile != null)
                    && !compiled.hasErrors()) {
                collected.addAll(compiled.instructions());
            }

            if (eventsCheck && !compiled.hasErrors()) {
                for (com.uniyaml.core.Instruction instruction : compiled.instructions()) {
                    if (instruction.directive().equals("on") && instruction.value() instanceof List<?> list) {
                        for (Object value : list) {
                            if (value instanceof com.uniyaml.core.event.EventBinding binding) {
                                bindings.add(binding);
                            }
                        }
                    }
                }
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

        out.printf(com.uniyaml.core.Docs.fmt("%n共 %d 个文件，%d 个通过，%d 个有错误；错误 %d 条，警告 %d 条，用时 %d ms%n", "%n%d files, %d passed, %d with errors; %d errors, %d warnings, %d ms%n"),
                files.size(), files.size() - failedFiles, failedFiles, errors, warnings, elapsedMillis);

        if (recipesFile != null) {
            com.uniyaml.core.topology.TopologyBaseline.INSTANCE.load(recipesFile);
            out.printf(com.uniyaml.core.Docs.fmt("已加载配方基线：%d 条%n", "Loaded recipe baseline: %d recipes%n"),
                    com.uniyaml.core.topology.TopologyBaseline.INSTANCE.entries().size());
        }
        if (com.uniyaml.core.topology.TopologyBaseline.INSTANCE.loaded()) {
            var topoGenerated = new java.util.LinkedHashMap<String, String>();
            var topoDiagnostics = new java.util.ArrayList<com.uniyaml.core.Diagnostic>();
            topoGenerated.putAll(com.uniyaml.core.DatapackEmitter.emit(collected, topoDiagnostics));
            var anchorSpan = new com.uniyaml.core.SourceSpan(java.nio.file.Path.of("topology.yaml"), 1, 1, 1, 1);
            var topo = com.uniyaml.core.topology.TopologyAnalyzer.analyze(
                    com.uniyaml.core.topology.TopologyBaseline.INSTANCE.entries(),
                    com.uniyaml.core.topology.RecipeGraphEntries.fromPack(topoGenerated),
                    filtersFrom(collected), anchorSpan, topologyFrom(collected));
            var assertions = assertionsFrom(collected);
            if (!assertions.isEmpty()) {
                var addedEntries = com.uniyaml.core.topology.RecipeGraphEntries.fromPack(topoGenerated);
                var finalEntries = com.uniyaml.core.assertion.AssertionChecker.finalEntries(
                        com.uniyaml.core.topology.TopologyBaseline.INSTANCE.entries(),
                        addedEntries, filtersFrom(collected));
                for (com.uniyaml.core.Diagnostic diagnostic : com.uniyaml.core.assertion.AssertionChecker
                        .check(assertions, finalEntries, topoGenerated)) {
                    out.printf("%s[%s]: %s  @%s%n", diagnostic.isError() ? "error" : "warning",
                            diagnostic.code(), diagnostic.message(),
                            diagnostic.span().shortLocation());
                }
            }

            for (com.uniyaml.core.Diagnostic diagnostic : topo) {
                out.printf("warning[%s]: %s  @%s%n", diagnostic.code(), diagnostic.message(),
                        diagnostic.span().shortLocation());
            }
        }
        int packFailures = 0;
        if (emitDir != null || packDir != null || packCheck || manifestCheck) {
            java.util.Map<String, String> generated =
                    com.uniyaml.core.DatapackEmitter.emit(collected, emitDiagnostics);
            if (recipesFile != null) {
                generated.putAll(com.uniyaml.core.patch.RecipePatcher.apply(
                        recipesFile, patchesFrom(collected), emitDiagnostics));
            }

            for (com.uniyaml.core.Diagnostic diagnostic : emitDiagnostics) {
                out.println("warning[" + diagnostic.code() + "]: " + diagnostic.message());
            }

            if (manifestCheck) {
                out.println(com.uniyaml.core.ContentManifest.of(generated, ""));
                out.printf(com.uniyaml.core.Docs.fmt("清单包含 %d 个文件%n", "Manifest contains %d files%n"), generated.size());
            }

            if (emitDir != null) {
                out.printf(com.uniyaml.core.Docs.fmt("已写出 %d 个数据包文件到 %s%n", "Wrote %d datapack file(s) to %s%n"),
                        writeFiles(emitDir, generated), emitDir.toAbsolutePath());
            }

            if (packDir != null) {
                java.util.Map<String, String> complete = new java.util.LinkedHashMap<>(generated);
                complete.put("pack.mcmeta", com.uniyaml.core.pack.PackMeta.json("UniYAML scripts"));
                out.printf(com.uniyaml.core.Docs.fmt("已写出资源包（含 pack.mcmeta）%d 个文件到 %s%n", "Wrote resource pack (%d files, incl. pack.mcmeta) to %s%n"),
                        writeFiles(packDir, complete), packDir.toAbsolutePath());
            }

            if (packCheck) {
                packFailures = runPackCheck(generated, out);
            }
        }

        if (varsCheck) {
            runVarsCheck(out);
        }

        if (refsCheck) {
            runRefsCheck(out);
        }

        if (filtersCheck) {
            runFilterCheck(collected, out);
        }

        if (eventsCheck) {
            runEventCheck(bindings, out);
        }

        // Demo files: the exit code reflects the self test only, otherwise `--vars` is always 1.
        boolean selfCheckOnly = defaultTargets
                && (varsCheck || refsCheck || filtersCheck || eventsCheck);
        if ((errors > 0 && !selfCheckOnly) || packFailures > 0) {
            System.exit(1);
        }
    }

    private static void runEventCheck(List<com.uniyaml.core.event.EventBinding> bindings, PrintStream out) {
        out.println("\n== 事件绑定（dry-run，样例值来自事件定义）==");
        if (bindings.isEmpty()) {
            out.println("  （没有 on 指令）");
            return;
        }

        for (com.uniyaml.core.event.EventBinding binding : bindings) {
            var spec = com.uniyaml.core.event.EventRegistry.get(binding.eventId()).orElse(null);
            java.util.Map<String, Object> sample = spec == null ? java.util.Map.of() : spec.sampleValues();

            boolean wired = spec == null || spec.wired();
            out.printf("  %s%s  @%s%n", binding.eventId(), wired ? "" : "（未接线，不会触发）",
                    binding.span().shortLocation());
            for (com.uniyaml.core.event.EventBinding.Condition condition : binding.conditions()) {
                Object value = com.uniyaml.core.event.Evaluator.eval(condition.expr(), sample::get);
                out.printf("    条件 %-40s → %s%n", "`" + condition.source() + "`",
                        com.uniyaml.core.event.Evaluator.truthy(value));
            }
            out.printf("    动作: %s%n", binding.actions().stream()
                    .map(com.uniyaml.core.event.EventBinding.ActionCall::id)
                    .collect(java.util.stream.Collectors.joining(", ")));
            out.printf("    总判定: %s%n",
                    com.uniyaml.core.event.Evaluator.allConditions(binding.conditions(), sample)
                            ? "触发" : "不触发");
        }
    }

    private static int runPackCheck(java.util.Map<String, String> generated, PrintStream out) {
        java.util.Map<String, String> complete = new java.util.LinkedHashMap<>(generated);
        complete.put("pack.mcmeta", com.uniyaml.core.pack.PackMeta.json("UniYAML scripts"));

        com.uniyaml.core.pack.PackIndex index = com.uniyaml.core.pack.PackIndex.of(complete);
        int failures = 0;
        out.println("\n== 包索引自检 ==");

        failures += check(index.size() == complete.size(),
                "索引条目数 " + index.size() + " == 输入 " + complete.size(), out);

        failures += check(!index.namespaces(com.uniyaml.core.pack.PackIndex.Kind.DATA).isEmpty(),
                "数据包命名空间: " + index.namespaces(com.uniyaml.core.pack.PackIndex.Kind.DATA), out);

        failures += check(!index.namespaces(com.uniyaml.core.pack.PackIndex.Kind.RESOURCES).isEmpty(),
                "资源包命名空间: " + index.namespaces(com.uniyaml.core.pack.PackIndex.Kind.RESOURCES), out);

        int dataFiles = 0;
        int resolvable = 0;
        for (String path : complete.keySet()) {
            if (!path.startsWith("data/")) {
                continue;
            }
            dataFiles++;
            String rest = path.substring("data/".length());
            int slash = rest.indexOf('/');
            String namespace = rest.substring(0, slash);
            String resource = rest.substring(slash + 1);
            if (index.resource(com.uniyaml.core.pack.PackIndex.Kind.DATA, namespace, resource) != null) {
                resolvable++;
            }
        }
        failures += check(dataFiles > 0 && resolvable == dataFiles,
                "data 资源可逐个查到: " + resolvable + "/" + dataFiles, out);

        java.util.Map<String, byte[]> recipes =
                index.list(com.uniyaml.core.pack.PackIndex.Kind.DATA, "uniyaml", "recipe");
        failures += check(!recipes.isEmpty() && recipes.keySet().stream().allMatch(name -> name.endsWith(".json")),
                "list(recipe) 返回 " + recipes.size() + " 个文件且都是 .json", out);

        java.util.Map<String, byte[]> root = index.rootFiles();
        failures += check(root.containsKey("pack.mcmeta"),
                "根目录包含 pack.mcmeta", out);
        failures += check(root.containsKey("pack.mcmeta")
                        && new String(root.get("pack.mcmeta"), StandardCharsets.UTF_8).contains("\"pack_format\": 48"),
                "pack.mcmeta 的 pack_format 是 48", out);

        // Hot reload relies on a stable content hash; this checks stability and sensitivity.
        String hash = com.uniyaml.core.ContentHash.of(complete);
        failures += check(hash.equals(com.uniyaml.core.ContentHash.of(complete)),
                "内容哈希稳定: " + hash.substring(0, 12) + "…", out);

        java.util.Map<String, String> mutated = new java.util.LinkedHashMap<>(complete);
        mutated.put("data/uniyaml/tags/item/gems.json", "{\"values\":[]}");
        failures += check(!hash.equals(com.uniyaml.core.ContentHash.of(mutated)),
                "内容变化会改变哈希（触发追加重载）", out);

        out.printf("自检结果: %s（%d 项失败）%n", failures == 0 ? "全部通过" : "有失败", failures);
        return failures;
    }

    private static int runYamlCheck(PrintStream out) {
        out.println("\n== YAML 1.2 解析自检 ==");
        String text = "yes_value: yes\non_value: on\ndec: 012\noct: 0o12\n"
                + "hex: 0x10\nbool: true\nbase: &b\n  x: 1\nchild:\n  <<: *b\n  y: 2\n";
        var result = com.uniyaml.core.YamlReader.read(
                new com.uniyaml.core.SourceFile(Path.of("yaml12.yaml"), text));
        if (result.root() == null) {
            out.println("  [FAIL] 解析失败: " + result.diagnostics());
            return 1;
        }
        com.uniyaml.core.YamlMap root = (com.uniyaml.core.YamlMap) result.root();
        int failures = 0;
        failures += check("yes".equals(scalar(root, "yes_value")), "yes 是字符串", out);
        failures += check("on".equals(scalar(root, "on_value")), "on 是字符串", out);
        failures += check(number(root, "dec") == 12, "012 是十进制 12", out);
        failures += check(number(root, "oct") == 10, "0o12 是八进制 10", out);
        failures += check(number(root, "hex") == 16, "0x10 是十六进制 16", out);
        failures += check(Boolean.TRUE.equals(scalar(root, "bool")), "true 是布尔", out);
        com.uniyaml.core.YamlNode childNode = scalarNode(root, "child");
        com.uniyaml.core.YamlMap child = childNode instanceof com.uniyaml.core.YamlMap map
                ? map : null;
        failures += check(child != null && child.entry("x").isPresent()
                && number(child, "x") == 1 && number(child, "y") == 2,
                "合并键 << 仍然生效", out);
        var dup = com.uniyaml.core.YamlReader.read(
                new com.uniyaml.core.SourceFile(Path.of("dup.yaml"), "a: 1\na: 2\n"));
        failures += check(dup.diagnostics().stream().anyMatch(d -> d.code().equals("UY008")),
                "重复键仍报 UY008", out);
        out.printf("YAML 1.2 自检: %s（%d 项失败）%n",
                failures == 0 ? "全部通过" : "有失败", failures);
        return failures;
    }

    private static com.uniyaml.core.YamlNode scalarNode(com.uniyaml.core.YamlMap map,
                                                        String key) {
        return map.entry(key).map(com.uniyaml.core.YamlEntry::value).orElse(null);
    }

    private static Object scalar(com.uniyaml.core.YamlMap map, String key) {
        com.uniyaml.core.YamlNode node = scalarNode(map, key);
        return node instanceof com.uniyaml.core.YamlScalar scalar ? scalar.value() : null;
    }

    private static int number(com.uniyaml.core.YamlMap map, String key) {
        Object value = scalar(map, key);
        return value instanceof Number number ? number.intValue() : Integer.MIN_VALUE;
    }

    private static int check(boolean condition, String description, PrintStream out) {
        out.println((condition ? "  [OK]   " : "  [FAIL] ") + description);
        return condition ? 0 : 1;
    }

    private static void runScan(Path instanceDir, Path vanillaJar, Path scanOut, PrintStream out) {
        out.println("\n== 零启动扫描 ==");
        out.printf(com.uniyaml.core.Docs.fmt("实例 %s%n", "Instance %s%n"), instanceDir.toAbsolutePath());
        if (vanillaJar != null) {
            out.printf(com.uniyaml.core.Docs.fmt("原版 jar %s%n", "Vanilla jar %s%n"), vanillaJar.toAbsolutePath());
        }
        long started = System.nanoTime();
        var result = com.uniyaml.core.scan.InstanceScan.scan(instanceDir, vanillaJar);
        Path target = scanOut != null ? scanOut
                : instanceDir.resolve("config").resolve("uniyaml");
        // A game-exported snapshot is more accurate than the scan (99% vs 84% precision): do not overwrite.
        if (scanOut == null && com.uniyaml.core.scan.InstanceScan.hasRuntimeSnapshot(target)) {
            out.println(com.uniyaml.core.Docs.fmt("该实例已有一份跑过游戏导出的真实快照，扫描结果精度更低，默认不覆盖。", "This instance already has a real snapshot exported by the game; the scan is less accurate, so it is not overwritten by default."));
            out.println(com.uniyaml.core.Docs.fmt("要写到别处：--scan-out <目录>；确认要覆盖：先删掉 config/uniyaml 下的快照。", "Write elsewhere with --scan-out <dir>; to overwrite, delete the snapshots under config/uniyaml first."));
            System.exit(1);
            return;
        }
        try {
            com.uniyaml.core.scan.InstanceScan.write(target, result);
        } catch (IOException e) {
            out.println(com.uniyaml.core.Docs.fmt("写出快照失败: ", "Failed to write the snapshot: ") + e.getMessage());
            System.exit(1);
            return;
        }
        long elapsed = (System.nanoTime() - started) / 1_000_000L;

        out.printf(com.uniyaml.core.Docs.fmt("扫描 %d 个 jar，用时 %d ms%n", "Scanned %d jar(s) in %d ms%n"), result.jars(), elapsed);
        out.printf(com.uniyaml.core.Docs.fmt("物品 %d、方块 %d、物品标签 %d、方块标签 %d%n", "Items %d, blocks %d, item tags %d, block tags %d%n"),
                result.items().size(), result.blocks().size(),
                result.itemTags().size(), result.blockTags().size());
        out.printf(com.uniyaml.core.Docs.fmt("显示名 en_us %d / zh_cn %d%n", "Display names en_us %d / zh_cn %d%n"),
                result.namesEn().size(), result.namesZh().size());
        for (var entry : result.universe().entrySet()) {
            out.printf(com.uniyaml.core.Docs.fmt("注册表 %-12s %d%n", "Registry %-12s %d%n"), entry.getKey(), entry.getValue().size());
        }
        result.notes().stream().limit(5).forEach(note -> out.println("  " + note));
        out.printf(com.uniyaml.core.Docs.fmt("已写出快照 → %s%n", "Wrote snapshot -> %s%n"), target.toAbsolutePath());
        out.println("仍需要启动游戏才能拿到的：契约（codec 探测）、代码侧注册表（属性/效果/音效）。");
    }

    private static void runSafetyCheck(PrintStream out) {
        out.println("\n== 路径安全自检 ==");
        int failures = 0;

        failures += check(!com.uniyaml.core.ResourceId.isValid("uniyaml:../../evil"),
                "id 里的 .. 被拒绝", out);
        failures += check(!com.uniyaml.core.ResourceId.isValid("uniyaml:a/../b"),
                "路径中间的 .. 被拒绝", out);
        failures += check(!com.uniyaml.core.ResourceId.isValid("..:x"), "命名空间 .. 被拒绝", out);
        failures += check(!com.uniyaml.core.ResourceId.isValid("uniyaml:."), "路径 . 被拒绝", out);
        failures += check(!com.uniyaml.core.ResourceId.isValid("uniyaml:a//b"), "空路径段被拒绝", out);
        failures += check(com.uniyaml.core.ResourceId.isValid("uniyaml:ruby_block"), "普通 id 通过", out);
        failures += check(com.uniyaml.core.ResourceId.isValid("uniyaml:blocks/ruby_ore"),
                "带斜杠的 id 通过", out);

        // End to end: a recipe id containing .. must be rejected and produce no file.
        String text = """
                recipes:
                  "uniyaml:../../evil":
                    type: minecraft:crafting_shapeless
                    ingredients: [minecraft:stone]
                    result: {item: minecraft:stone, count: 1}
                """;
        var diagnostics = new ArrayList<com.uniyaml.core.Diagnostic>();
        var compiled = new com.uniyaml.core.ScriptCompiler(com.uniyaml.core.DirectiveRegistry.builtin())
                .compile(new com.uniyaml.core.SourceFile(java.nio.file.Path.of("evil.yaml"), text));
        diagnostics.addAll(compiled.diagnostics());
        var generated = com.uniyaml.core.DatapackEmitter.emit(compiled.instructions(), diagnostics);
        failures += check(generated.isEmpty(), "越界 id 不产出数据包文件", out);
        failures += check(diagnostics.stream().anyMatch(d -> d.code().equals("UY021")),
                "越界 id 报 UY021", out);

        // Last line of defence: writeFiles must never escape the output directory.
        boolean refused;
        try {
            Path dir = Files.createTempDirectory("uniyaml-safety");
            writeFiles(dir, java.util.Map.of("../escape.json", "{}"));
            refused = false;
        } catch (IOException e) {
            refused = true;
        }
        failures += check(refused, "writeFiles 拒绝目录外路径（兜底）", out);

        out.printf("%n路径安全: %s（%d 项失败）%n", failures == 0 ? "全部通过" : "有失败", failures);
        if (failures > 0) {
            System.exit(1);
        }
    }

    private static void runVersionCheck(PrintStream out) {
        var previous = com.uniyaml.core.McVersion.current();
        int failures = 0;
        out.println("\n== 版本差异自检 ==");
        try {
            var samples = new java.util.LinkedHashMap<com.uniyaml.core.McVersion,
                    java.util.Map<String, String>>();
            for (var version : com.uniyaml.core.McVersion.all()) {
                samples.put(version, emitVersionSample(version));
            }

            for (var entry : samples.entrySet()) {
                var version = entry.getKey();
                com.uniyaml.core.McVersion.current(version);
                var generated = entry.getValue();
                out.printf("%n  [%s] %d 个文件%n", version.id(), generated.size());

                String recipeDir = version == com.uniyaml.core.McVersion.V1_20_1 ? "recipes" : "recipe";
                String advancementDir = version == com.uniyaml.core.McVersion.V1_20_1
                        ? "advancements" : "advancement";
                String lootDir = version == com.uniyaml.core.McVersion.V1_20_1
                        ? "loot_tables" : "loot_table";
                String tagDir = version == com.uniyaml.core.McVersion.V1_20_1 ? "items" : "item";

                failures += check(generated.containsKey("data/uniyaml/" + recipeDir + "/probe.json"),
                        version.id() + " 配方目录 " + recipeDir + "/", out);
                failures += check(generated.containsKey(
                                "data/uniyaml/" + advancementDir + "/probe.json"),
                        version.id() + " 进度目录 " + advancementDir + "/", out);
                failures += check(generated.containsKey(
                                "data/uniyaml/" + lootDir + "/blocks/probe.json"),
                        version.id() + " 战利品目录 " + lootDir + "/", out);
                failures += check(generated.containsKey("data/uniyaml/tags/" + tagDir + "/probe.json"),
                        version.id() + " 标签目录 tags/" + tagDir + "/", out);

                String recipe = generated.getOrDefault(
                        "data/uniyaml/" + recipeDir + "/probe.json", "");
                String stackKey = version == com.uniyaml.core.McVersion.V1_20_1 ? "item" : "id";
                failures += check(recipe.contains("\"" + stackKey + "\": \"minecraft:stone\""),
                        version.id() + " 产物字段用 " + stackKey, out);

                String packMeta = com.uniyaml.core.pack.PackMeta.json("probe");
                failures += check(packMeta.contains("\"pack_format\": " + version.dataPackFormat()),
                        version.id() + " 数据包格式 " + version.dataPackFormat(), out);
                failures += check(packMeta.contains("supported_formats")
                                == version.supportsSupportedFormats(),
                        version.id() + (version.supportsSupportedFormats()
                                ? " 写 supported_formats" : " 不写 supported_formats"), out);
            }

            com.uniyaml.core.McVersion.current(com.uniyaml.core.McVersion.V1_20_1);
            failures += check(com.uniyaml.core.DatapackSchema.fullPath("loot_table/x", "m")
                            .equals("data/m/loot_tables/x.json"),
                    "1.20.1 下 1.21 简写被改成复数", out);
            com.uniyaml.core.McVersion.current(com.uniyaml.core.McVersion.V1_21_1);
            failures += check(com.uniyaml.core.DatapackSchema.fullPath("loot_tables/x", "m")
                            .equals("data/m/loot_table/x.json"),
                    "1.21.1 下 1.20 简写被改成单数", out);
        } finally {
            com.uniyaml.core.McVersion.current(previous);
        }

        out.printf("%n版本差异: %s（%d 项失败）%n", failures == 0 ? "全部通过" : "有失败", failures);
        if (failures > 0) {
            System.exit(1);
        }
    }

    private static java.util.Map<String, String> emitVersionSample(
            com.uniyaml.core.McVersion version) {
        com.uniyaml.core.McVersion.current(version);
        String text = """
                recipes:
                  uniyaml:probe:
                    type: minecraft:crafting_shapeless
                    ingredients: [minecraft:stone]
                    result: {item: minecraft:stone, count: 1}
                advancement:
                  uniyaml:probe:
                    title: probe
                    description: probe
                    icon: minecraft:stone
                    criteria:
                      tick: {trigger: minecraft:tick}
                loot:
                  uniyaml:probe:
                    drops:
                      - item: minecraft:stone
                tags:
                  item:
                    uniyaml:probe:
                      add: [minecraft:stone]
                """;
        var diagnostics = new ArrayList<com.uniyaml.core.Diagnostic>();
        var compiled = new com.uniyaml.core.ScriptCompiler(
                com.uniyaml.core.DirectiveRegistry.builtin())
                .compile(new com.uniyaml.core.SourceFile(
                        java.nio.file.Path.of("version-probe.yaml"), text));
        diagnostics.addAll(compiled.diagnostics());
        return com.uniyaml.core.DatapackEmitter.emit(compiled.instructions(), diagnostics);
    }

    private static void runProbeCheck(PrintStream out) {
        java.util.Set<String> candidates = new java.util.TreeSet<>();
        com.uniyaml.core.recipe.RecipeSchemas.all().forEach(type -> candidates.addAll(type.fieldNames()));
        candidates.add("bogus_field");

        com.uniyaml.core.contract.RecipeProbe probe =
                new com.uniyaml.core.contract.RecipeProbe(new SimulatedOracle());

        int fieldTp = 0;
        int fieldFp = 0;
        int fieldFn = 0;
        int requiredMatches = 0;
        int types = 0;

        out.println("\n== 契约探测自检（模拟 oracle） ==");
        out.printf("%-34s %8s %8s%n", "type", "字段", "必填");

        for (com.uniyaml.core.recipe.RecipeType type : com.uniyaml.core.recipe.RecipeSchemas.all()) {
            com.uniyaml.core.contract.ProbedContract probed = probe.probe(type.id(), candidates);
            types++;

            java.util.Set<String> truthFields = new java.util.LinkedHashSet<>(type.fieldNames());
            java.util.Set<String> foundFields = probed.fields().stream()
                    .map(com.uniyaml.core.contract.ProbedContract.Field::name)
                    .collect(java.util.stream.Collectors.toCollection(java.util.LinkedHashSet::new));

            java.util.Set<String> truthRequired = type.fields().stream()
                    .filter(com.uniyaml.core.recipe.RecipeField::required)
                    .map(com.uniyaml.core.recipe.RecipeField::name)
                    .collect(java.util.stream.Collectors.toCollection(java.util.LinkedHashSet::new));
            java.util.Set<String> foundRequired = new java.util.LinkedHashSet<>(probed.requiredNames());

            int tp = 0;
            for (String name : foundFields) {
                if (truthFields.contains(name)) {
                    tp++;
                }
            }
            fieldTp += tp;
            fieldFp += foundFields.size() - tp;
            fieldFn += truthFields.size() - tp;

            boolean requiredOk = truthRequired.equals(foundRequired);
            if (requiredOk) {
                requiredMatches++;
            }

            out.printf("%-34s %5d/%-3d %5s%n",
                    type.id().replace("minecraft:", ""),
                    foundFields.size(), truthFields.size(),
                    requiredOk ? "✓" : "✗ " + foundRequired + " vs " + truthRequired);
        }

        double precision = fieldTp + fieldFp == 0 ? 1.0 : (double) fieldTp / (fieldTp + fieldFp);
        double recall = fieldTp + fieldFn == 0 ? 1.0 : (double) fieldTp / (fieldTp + fieldFn);

        out.printf("%n类型 %d；字段 precision=%.3f recall=%.3f；必填集合一致 %d/%d%n",
                types, precision, recall, requiredMatches, types);

        if (fieldFp > 0 || fieldFn > 0 || requiredMatches < types) {
            out.println("探测结果与基线不一致");
            System.exit(1);
        }
    }

    private static void runNormalize(Path in, Path outPath, PrintStream out) {
        long maxBytes = 4L * 1024 * 1024;

        try {
            if (!Files.isRegularFile(in)) {
                out.println("找不到契约文件: " + in);
                System.exit(1);
                return;
            }
            long size = Files.size(in);
            if (size > maxBytes) {
                out.println("文件过大（" + size + " 字节，上限 4 MiB）: " + in);
                System.exit(1);
                return;
            }

            Object raw = com.uniyaml.core.contract.ContractValidator.read(Files.readString(in));
            var issues = com.uniyaml.core.contract.ContractValidator.validate(raw);
            if (!issues.isEmpty()) {
                out.printf("契约文件不合规（%d 项）:%n", issues.size());
                issues.forEach(issue -> out.println("  - " + issue));
                System.exit(1);
                return;
            }

            String canonical = com.uniyaml.core.JsonCanonical.write(raw);
            if (outPath == null) {
                out.println(canonical);
            } else {
                Path parent = outPath.toAbsolutePath().getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }
                Files.writeString(outPath, canonical);
                out.println("已写出规范形式: " + outPath.toAbsolutePath());
            }
        } catch (IOException e) {
            out.println("无法处理 " + in + ": " + e.getMessage());
            System.exit(1);
        }
    }

    private static void runConformance(Path root, PrintStream out, boolean write) throws IOException {
        if (!Files.isDirectory(root)) {
            out.println("找不到一致性用例目录: " + root);
            System.exit(1);
            return;
        }

        List<Path> cases;
        try (var walk = Files.list(root)) {
            cases = walk.filter(Files::isDirectory)
                    .sorted(Comparator.comparing(Path::toString))
                    .toList();
        }

        int passed = 0;
        int failed = 0;
        out.println("\n== 一致性用例 ==");

        for (Path dir : cases) {
            String name = dir.getFileName().toString();
            Path envFile = dir.resolve("environment.json");
            Path inputDir = dir.resolve("input");

            if (!Files.isRegularFile(envFile) || !Files.isDirectory(inputDir)) {
                out.println("  [SKIP] " + name + "（缺 environment.json 或 input/）");
                continue;
            }

            var environment = readEnvironment(envFile);
            List<com.uniyaml.core.contract.ContractFile> files = new ArrayList<>();
            try (var walk = Files.list(inputDir)) {
                for (Path file : walk.filter(Files::isRegularFile)
                        .filter(path -> path.toString().endsWith(".json"))
                        .sorted(Comparator.comparing(Path::toString)).toList()) {
                    files.add(com.uniyaml.core.contract.ContractFile.parse(
                            Files.readString(file), file.getFileName().toString()));
                }
            }

            var registry = com.uniyaml.core.contract.ContractMerger.merge(files, environment);
            String actual = com.uniyaml.core.contract.ContractReport.toJson(registry, environment);
            Path expectedFile = dir.resolve("expected.json");

            if (write) {
                Files.writeString(expectedFile, actual);
                out.println("  [写入] " + name);
                continue;
            }

            if (!Files.isRegularFile(expectedFile)) {
                out.println("  [FAIL] " + name + "（缺 expected.json）");
                failed++;
                continue;
            }

            boolean ok = com.uniyaml.core.JsonEquality.equal(
                    com.uniyaml.core.contract.ContractValidator.read(actual),
                    com.uniyaml.core.contract.ContractValidator.read(Files.readString(expectedFile)));

            out.println((ok ? "  [PASS] " : "  [FAIL] ") + name);
            if (!ok) {
                out.println("    实际: " + firstLine(actual));
                out.println("    期望: " + firstLine(Files.readString(expectedFile)));
                failed++;
            } else {
                passed++;
            }
        }

        out.printf("一致性用例: %d 通过，%d 失败%n", passed, failed);
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static com.uniyaml.core.contract.Environment readEnvironment(Path file) throws IOException {
        Object root = com.uniyaml.core.contract.ContractValidator.read(Files.readString(file));
        if (!(root instanceof java.util.Map<?, ?> map)) {
            throw new IllegalArgumentException(file + ": environment.json 必须是对象");
        }
        java.util.Map<String, String> modVersions = new java.util.LinkedHashMap<>();
        if (map.get("modVersions") instanceof java.util.Map<?, ?> mods) {
            mods.forEach((key, value) -> modVersions.put(String.valueOf(key), String.valueOf(value)));
        }
        return new com.uniyaml.core.contract.Environment(
                envString(map, "minecraft"),
                envString(map, "loader"),
                envString(map, "loaderVersion"),
                modVersions);
    }

    private static String envString(java.util.Map<?, ?> map, String key) {
        Object value = map.get(key);
        return value == null ? "" : String.valueOf(value);
    }

    private static String firstLine(String text) {
        int newline = text.indexOf('\n');
        String line = newline < 0 ? text : text.substring(0, newline);
        return line.length() > 100 ? line.substring(0, 100) + "…" : line;
    }

    /**
     * Contract coverage report: which types may report errors, which only feed completion,
     * and which fields the probe missed.
     *
     * <p>Checkpoint for CI: contracts are build artefacts ({@code /uniyaml probe all}), so
     * coverage regressions should surface here instead of as false errors in game.</p>
     */
    private static void runContractsReport(Path dir, PrintStream out) {
        var library = com.uniyaml.core.contract.ContractLibrary.INSTANCE;
        library.load(dir);

        out.println(com.uniyaml.core.Docs.fmt("\n== Contract coverage ==", "\n== Contract coverage =="));
        out.printf(com.uniyaml.core.Docs.fmt("目录 %s：%d 个文件、%d 个配方类型%n", "Directory %s: %d files, %d recipe types%n"), dir, library.fileCount(), library.typeCount());

        int unreliable = 0;
        int stale = 0;
        int staleReliable = 0;
        List<String> details = new ArrayList<>();
        for (var entry : library.all().values()) {
            if (!entry.reliable()) {
                unreliable++;
                details.add(String.format("  [不可靠] %-42s %s", entry.typeId(), entry.coverage()));
            }
            List<String> uncovered = entry.uncoveredFields();
            if (!uncovered.isEmpty()) {
                stale++;
                if (entry.reliable()) {
                    staleReliable++;
                }
                details.add(String.format("  [未收录] %-42s %s 观察到: %s",
                        entry.typeId(), entry.reliable() ? "已验证契约" : "不可靠契约",
                        String.join(", ", uncovered)));
            }
        }
        details.stream().limit(40).forEach(out::println);
        if (details.size() > 40) {
            out.printf("  …还有 %d 行%n", details.size() - 40);
        }
        out.printf(com.uniyaml.core.Docs.fmt("可靠 %d / 不可靠 %d；有未收录字段的类型 %d 个（其中已验证 %d 个）%n", "reliable %d / unreliable %d; types with uncovered fields: %d (verified %d)%n"),
                library.typeCount() - unreliable, unreliable, stale, staleReliable);
        if (staleReliable > 0) {
            // A verified contract missing observed fields contradicts itself: not trustworthy.
            out.println("提示: 已验证契约漏字段，服务端执行 /uniyaml probe all 重新探测。");
            System.exit(1);
        }
        if (unreliable > 0) {
            out.println("说明: 不可靠契约只用于补全，不参与报错；重探后覆盖度会提高。");
        }
    }

    private static void runContractsCheck(Path dir, PrintStream out) throws IOException {
        List<com.uniyaml.core.contract.ContractFile> files = new ArrayList<>();
        List<String> parseErrors = new ArrayList<>();

        try (var walk = Files.walk(dir)) {
            for (Path file : walk.filter(Files::isRegularFile)
                    .filter(path -> path.toString().endsWith(".json"))
                    .sorted(Comparator.comparing(Path::toString))
                    .toList()) {
                try {
                    files.add(com.uniyaml.core.contract.ContractFile.parse(
                            Files.readString(file), file.getFileName().toString()));
                } catch (Exception e) {
                    parseErrors.add(e.getMessage());
                }
            }
        } catch (IOException e) {
            out.println("无法读取契约目录 " + dir + ": " + e.getMessage());
            System.exit(1);
            return;
        }

        var environment = new com.uniyaml.core.contract.Environment(
                "1.21.1", "neoforge", "21.1.251", java.util.Map.of("create", "6.0.4"));
        var registry = com.uniyaml.core.contract.ContractMerger.merge(files, environment);

        out.println("\n== 契约治理自检 ==");
        out.printf("环境: mc=%s loader=%s %s，create=%s%n",
                environment.minecraft(), environment.loader(), environment.loaderVersion(),
                environment.modVersions().get("create"));

        out.println("文件:");
        for (var file : files) {
            out.printf("  %-30s tier=%-10s mc=%s%n", file.origin(), file.tier(), file.minecraft());
        }
        registry.rejectedFiles().forEach(entry -> out.println("  [拒绝] " + entry.file() + " — " + entry.reason()));
        registry.staleFiles().forEach(entry -> out.println("  [过期] " + entry.file() + " — " + entry.reason()));

        out.println("解析结果:");
        for (var contract : registry.contracts().values()) {
            out.printf("  %-18s tier=%-10s %s  字段 %d%s%n", contract.id(), contract.tier(),
                    contract.authoritative() ? "A级" : "B级", contract.fields().size(),
                    contract.disputedFields().isEmpty() ? "" : "（争议: " + contract.disputedFields() + "）");
            contract.fields().values().forEach(field -> out.printf("      %-18s %-8s %s%n",
                    field.name(), field.shape().label(), field.required() ? "必填" : "可选"));
        }

        out.println("冲突:");
        if (registry.conflicts().isEmpty()) {
            out.println("  （无）");
        }
        registry.conflicts().forEach(conflict -> out.printf("  %s.%s: %s（%s 压过 %s，%s）%n",
                conflict.contractId(), conflict.field(), conflict.detail(),
                conflict.winner(), conflict.loser(),
                conflict.resolvedByTrust() ? "按信任解决" : "同级争议"));

        int failures = 0;
        failures += check(parseErrors.isEmpty(), "所有契约文件可解析", out);
        failures += check(registry.rejectedFiles().size() == 1, "版本不匹配的文件被拒绝", out);
        failures += check(registry.staleFiles().size() == 1, "mod 版本过期的文件被排除", out);

        var crushing = registry.contracts().get("create:crushing");
        failures += check(crushing != null && crushing.authoritative(), "create:crushing 为 A 级", out);
        failures += check(crushing != null && crushing.fields().containsKey("heat_requirement"),
                "社区贡献的字段被合并", out);
        failures += check(crushing != null && !crushing.fields().get("processing_time").required(),
                "本地修正生效：processing_time 变为可选", out);
        failures += check(crushing != null && !crushing.fields().containsKey("stale_field"),
                "过期文件里的字段未被合并", out);
        failures += check(registry.conflicts().size() == 2 && registry.conflicts().stream()
                        .anyMatch(com.uniyaml.core.contract.ContractRegistry.Conflict::resolvedByTrust),
                "冲突按信任等级解决", out);

        var mixing = registry.contracts().get("create:mixing");
        failures += check(mixing != null && !mixing.authoritative()
                        && mixing.disputedFields().contains("chance"),
                "同级冲突判为争议，contract 降级为 B", out);

        // Structural validation: every bad line must be reported.
        int invalidIssues = 0;
        Path invalidDir = Path.of("examples", "contracts-invalid");
        if (Files.isDirectory(invalidDir)) {
            try (var walk = Files.walk(invalidDir)) {
                for (Path file : walk.filter(Files::isRegularFile)
                        .filter(path -> path.toString().endsWith(".json")).toList()) {
                    invalidIssues += com.uniyaml.core.contract.ContractValidator
                            .validateText(Files.readString(file)).size();
                }
            } catch (IOException e) {
                out.println("无法读取 " + invalidDir + ": " + e.getMessage());
            }
        }
        failures += check(invalidIssues >= 4,
                "非法契约文件被指出问题（" + invalidIssues + " 条）", out);

        Path yamlFixture = Path.of("examples", "contracts-local.yaml");
        if (Files.isRegularFile(yamlFixture)) {
            String yamlText = Files.readString(yamlFixture);
            Object raw = com.uniyaml.core.contract.ContractValidator.read(yamlText);
            var yamlIssues = com.uniyaml.core.contract.ContractValidator.validate(raw);
            failures += check(yamlIssues.isEmpty(), "手写 YAML 契约通过校验", out);

            String canonical = com.uniyaml.core.JsonCanonical.write(raw);
            boolean sorted = canonical.indexOf("\"contracts\"") < canonical.indexOf("\"loader\"");
            failures += check(sorted, "规范输出按对象键字典序排列", out);
            failures += check(com.uniyaml.core.contract.ContractValidator
                            .validateText(canonical).isEmpty(),
                    "规范输出可再次通过校验（幂等）", out);
        }

        Path unquoted = Path.of("examples", "contracts-invalid", "unquoted-version.yaml");
        if (Files.isRegularFile(unquoted)) {
            var issues = com.uniyaml.core.contract.ContractValidator
                    .validateText(Files.readString(unquoted));
            failures += check(issues.stream().anyMatch(issue -> issue.contains("加引号")),
                    "未加引号的版本号被拒绝并提示加引号", out);
        }

        if (failures > 0) {
            out.println("契约治理自检有失败");
            System.exit(1);
        }
    }

    private static final class SimulatedOracle implements com.uniyaml.core.contract.Oracle {
        @Override
        public Result probe(String typeId, java.util.Map<String, Object> document) {
            com.uniyaml.core.recipe.RecipeType type = com.uniyaml.core.recipe.RecipeSchemas.get(typeId);
            if (!type.known()) {
                return Result.fail("Unknown field: " + typeId);
            }

            for (java.util.Map.Entry<String, Object> entry : document.entrySet()) {
                if (entry.getKey().equals("type")) {
                    continue;
                }
                com.uniyaml.core.recipe.RecipeField spec = type.fields().stream()
                        .filter(field -> field.name().equals(entry.getKey()))
                        .findFirst()
                        .orElse(null);

                if (spec == null) {
                    return Result.fail("Unknown field: " + entry.getKey());
                }
                if (!matches(spec.kind(), entry.getValue())) {
                    return Result.fail("Expected " + spec.kind() + " but got " + shapeOf(entry.getValue()));
                }
            }

            for (com.uniyaml.core.recipe.RecipeField field : type.fields()) {
                if (field.required() && !document.containsKey(field.name())) {
                    return Result.fail("Missing required field: " + field.name());
                }
            }

            return Result.ok();
        }

        private static boolean matches(com.uniyaml.core.recipe.RecipeKind kind, Object value) {
            return switch (kind) {
                case STRING, ENUM -> value instanceof String;
                case INT -> value instanceof Integer || value instanceof Long;
                case FLOAT -> value instanceof Number;
                case BOOL -> value instanceof Boolean;
                case INGREDIENT -> value instanceof String || value instanceof java.util.Map
                        || value instanceof java.util.List;
                case INGREDIENT_LIST, PATTERN -> value instanceof java.util.List;
                case ITEM_STACK -> value instanceof String || value instanceof java.util.Map;
                case KEY_MAP -> value instanceof java.util.Map;
            };
        }

        private static String shapeOf(Object value) {
            return com.uniyaml.core.contract.JsonShape.of(value).label();
        }
    }

    private static void runGenerateCheck(PrintStream out) {
        int failures = 0;
        out.println("\n== 生成器自检 ==");

        String text = "generate:\n"
                + "  - for_each:\n"
                + "      items: [minecraft:iron_ingot, minecraft:gold_ingot]\n"
                + "    as: metal\n"
                + "    recipes:\n"
                + "      \"uniyaml:smelt_${metal.path}\":\n"
                + "        type: minecraft:smelting\n"
                + "        ingredient: {item: \"${metal}\"}\n"
                + "        result: {id: \"minecraft:iron_ingot\"}\n"
                + "        experience: 0.1\n"
                + "        cookingtime: 100\n";
        var compiled = new com.uniyaml.core.ScriptCompiler(
                com.uniyaml.core.DirectiveRegistry.builtin())
                .compile(new com.uniyaml.core.SourceFile(java.nio.file.Path.of("g.yaml"), text));
        var emitted = new java.util.LinkedHashMap<String, String>();
        for (var instruction : compiled.instructions()) {
            if ("recipes".equals(instruction.directive())
                    && instruction.value() instanceof java.util.Map<?, ?> map) {
                map.forEach((key, value) -> emitted.put(String.valueOf(key), String.valueOf(value)));
            }
        }
        failures += check(emitted.size() == 2, "items 数据源展开出 2 条配方", out);
        failures += check(emitted.keySet().stream().anyMatch(k -> k.contains("smelt_iron_ingot")),
                "${变量.path} 替换正确", out);

        String bad = "generate:\n"
                + "  - for_each:\n"
                + "      items: [minecraft:iron_ingot]\n"
                + "    recipes:\n"
                + "      \"uniyaml:x_${item}\":\n"
                + "        type: minecraft:smelting\n"
                + "        ingredient: {item: \"${item + 1}\"}\n"
                + "        result: {id: minecraft:iron_ingot}\n";
        var badCompiled = new com.uniyaml.core.ScriptCompiler(
                com.uniyaml.core.DirectiveRegistry.builtin())
                .compile(new com.uniyaml.core.SourceFile(java.nio.file.Path.of("b.yaml"), bad));
        failures += check(badCompiled.diagnostics().stream()
                        .anyMatch(d -> d.code().equals("UY049")),
                "表达式写法报 UY049", out);

        // Tag data sources need the snapshot.
        com.uniyaml.core.registry.RegistrySnapshot.INSTANCE.restore(
                java.util.Set.of("minecraft:iron_ingot"), java.util.Set.of(),
                java.util.Set.of("c:ingots"), java.util.Set.of());
        com.uniyaml.core.registry.RegistrySnapshot.INSTANCE.restoreTagContents(
                java.util.Map.of("c:ingots", java.util.List.of("minecraft:iron_ingot")),
                java.util.Map.of());
        String tagText = "generate:\n"
                + "  - for_each:\n"
                + "      tag: c:ingots\n"
                + "    recipes:\n"
                + "      \"uniyaml:tag_${item.path}\":\n"
                + "        type: minecraft:smelting\n"
                + "        ingredient: {item: \"${item}\"}\n"
                + "        result: {id: minecraft:iron_ingot}\n"
                + "        experience: 0.1\n"
                + "        cookingtime: 100\n";
        var tagCompiled = new com.uniyaml.core.ScriptCompiler(
                com.uniyaml.core.DirectiveRegistry.builtin())
                .compile(new com.uniyaml.core.SourceFile(java.nio.file.Path.of("t.yaml"), tagText));
        long tagRecipes = tagCompiled.instructions().stream()
                .filter(i -> "recipes".equals(i.directive()))
                .mapToLong(i -> i.value() instanceof java.util.Map<?, ?> m ? m.size() : 0)
                .sum();
        failures += check(tagRecipes == 1, "标签数据源展开", out);
        com.uniyaml.core.registry.RegistrySnapshot.INSTANCE.clear();

        if (failures > 0) {
            System.exit(1);
        }
    }
    private static void runPhases(java.util.List<Path> files, PrintStream out) {
        var store = new com.uniyaml.core.template.TemplateStore();
        var ignored = new java.util.ArrayList<com.uniyaml.core.Diagnostic>();
        for (Path file : files) {
            try {
                var read = com.uniyaml.core.YamlReader.read(
                        com.uniyaml.core.SourceFile.read(file));
                if (read.root() != null) {
                    store.collect(read.root(), ignored);
                }
            } catch (IOException e) {
            }
        }
        var compiler = new com.uniyaml.core.ScriptCompiler(
                com.uniyaml.core.DirectiveRegistry.builtin()).withTemplates(store);
        java.util.Map<String, String> phases = new java.util.TreeMap<>();
        for (Path file : files) {
            try {
                phases.put(file.toString(),
                        com.uniyaml.core.PhaseReport.classify(
                                compiler.compile(com.uniyaml.core.SourceFile.read(file))));
            } catch (IOException e) {
                phases.put(file.toString(), "unreadable");
            }
        }
        out.print(com.uniyaml.core.PhaseReport.of(phases));
    }
    private static void runPhaseCheck(PrintStream out) {
        int failures = 0;
        out.println("\n== 阶段划分自检 ==");

        String mixed = "items:\n  uniyaml:phase_gem:\n    texture: minecraft:item/diamond\n"
                + "recipes:\n  uniyaml:phase_gem_block:\n    type: minecraft:crafting_shaped\n"
                + "    pattern: [\"XX\", \"XX\"]\n"
                + "    key: {X: {item: uniyaml:phase_gem}}\n"
                + "    result: {id: minecraft:diamond_block}\n";
        var mixedCompiled = new com.uniyaml.core.ScriptCompiler(
                com.uniyaml.core.DirectiveRegistry.builtin())
                .compile(new com.uniyaml.core.SourceFile(java.nio.file.Path.of("mixed.yaml"), mixed));
        failures += check(mixedCompiled.diagnostics().stream()
                        .anyMatch(d -> d.code().equals("UY063")),
                "启动期与数据期混用告警", out);

        String startupOnly = "items:\n  uniyaml:phase_only:\n    texture: minecraft:item/diamond\n";
        var startupCompiled = new com.uniyaml.core.ScriptCompiler(
                com.uniyaml.core.DirectiveRegistry.builtin())
                .compile(new com.uniyaml.core.SourceFile(java.nio.file.Path.of("startup.yaml"),
                        startupOnly));
        failures += check(startupCompiled.diagnostics().stream()
                        .noneMatch(d -> d.code().equals("UY063")),
                "纯启动期文件不告警", out);

        String dataOnly = "tags:\n  item:\n    c:gems:\n      add: [minecraft:diamond]\n";
        var dataCompiled = new com.uniyaml.core.ScriptCompiler(
                com.uniyaml.core.DirectiveRegistry.builtin())
                .compile(new com.uniyaml.core.SourceFile(java.nio.file.Path.of("data.yaml"), dataOnly));
        failures += check(dataCompiled.diagnostics().stream()
                        .noneMatch(d -> d.code().equals("UY063")),
                "纯数据期文件不告警", out);

        failures += check(com.uniyaml.core.Phase.of("items") == com.uniyaml.core.Phase.STARTUP
                && com.uniyaml.core.Phase.of("recipes") == com.uniyaml.core.Phase.DATA
                && com.uniyaml.core.Phase.of("on") == com.uniyaml.core.Phase.RUNTIME,
                "指令到阶段的映射", out);

        if (failures > 0) {
            System.exit(1);
        }
    }

    private static void runItemsCheck(PrintStream out) {
        int failures = 0;
        out.println("\n== 物品组件自检 ==");

        try {
            java.nio.file.Path dir = java.nio.file.Files.createTempDirectory("uniyaml-items");
            String yaml = "items:\n"
                    + "  uniyaml:ruby_charm:\n"
                    + "    texture: minecraft:item/diamond\n"
                    + "    fire_resistant: true\n"
                    + "    unbreakable: true\n"
                    + "    attributes:\n"
                    + "      - attribute: minecraft:generic.armor\n"
                    + "        amount: 4\n"
                    + "        slot: head\n"
                    + "      - attribute: minecraft:generic.luck\n"
                    + "        amount: 1\n"
                    + "        operation: add_multiplied_base\n";
            java.nio.file.Files.writeString(dir.resolve("items.yaml"), yaml);
            var content = com.uniyaml.core.content.ContentBootstrap.load(dir);
            var def = content.items().get("uniyaml:ruby_charm");
            failures += check(def != null && def.attributes().size() == 2
                    && def.attributes().get(0).slot().equals("head")
                    && def.attributes().get(1).operation().equals("add_multiplied_base"),
                    "属性修饰解析与默认值", out);
            failures += check(def != null && Boolean.TRUE.equals(def.fireResistant())
                    && Boolean.TRUE.equals(def.unbreakable()), "组件布尔字段", out);

            String bad = "items:\n  uniyaml:bad_charm:\n    texture: minecraft:item/diamond\n"
                    + "    attributes:\n      - attribute: minecraft:generic.armor\n"
                    + "        amount: 1\n        operation: explode\n";
            java.nio.file.Files.writeString(dir.resolve("bad.yaml"), bad);
            var badContent = com.uniyaml.core.content.ContentBootstrap.load(dir);
            failures += check(badContent.diagnostics().stream()
                            .anyMatch(d -> d.code().equals("UY002")),
                    "非法 operation 被拒绝", out);

            java.nio.file.Files.deleteIfExists(dir.resolve("items.yaml"));
            java.nio.file.Files.deleteIfExists(dir.resolve("bad.yaml"));
            java.nio.file.Files.deleteIfExists(dir);
        } catch (Exception e) {
            failures += check(false, "物品组件自检异常: " + e.getMessage(), out);
        }

        if (failures > 0) {
            System.exit(1);
        }
    }

    private static void runApiCheck(PrintStream out) {
        int failures = 0;
        out.println("\n== 对外 API 自检 ==");

        com.uniyaml.core.registry.RegistrySnapshot.INSTANCE.restore(
                java.util.Set.of("minecraft:iron_ingot", "minecraft:torch"),
                java.util.Set.of("minecraft:furnace"),
                java.util.Set.of("c:ingots"), java.util.Set.of());
        com.uniyaml.core.registry.RegistrySnapshot.INSTANCE.restoreTagContents(
                java.util.Map.of("c:ingots", java.util.List.of("minecraft:iron_ingot")),
                java.util.Map.of());
        com.uniyaml.core.topology.TopologyBaseline.INSTANCE.restore(java.util.List.of(
                new com.uniyaml.core.recipe.RecipeGraph.Entry("r1", "minecraft:smelting",
                        java.util.List.of("minecraft:iron_ore"), java.util.List.of("minecraft:iron_ingot"))));

        failures += check(com.uniyaml.api.UniYaml.hasItem("minecraft:iron_ingot"), "hasItem", out);
        failures += check(!com.uniyaml.api.UniYaml.hasItem("minecraft:nope"), "hasItem 不存在", out);
        failures += check(com.uniyaml.api.UniYaml.tagItems("c:ingots")
                        .contains("minecraft:iron_ingot"), "tagItems", out);
        failures += check(com.uniyaml.api.UniYaml.recipesProducing("minecraft:iron_ingot")
                        .contains("r1"), "recipesProducing", out);
        failures += check(com.uniyaml.api.UniYaml.summary().contains("items=2"), "summary", out);

        com.uniyaml.core.registry.RegistrySnapshot.INSTANCE.clear();
        com.uniyaml.core.topology.TopologyBaseline.INSTANCE.restore(java.util.List.of());

        if (failures > 0) {
            System.exit(1);
        }
    }
    private static int countMatches(String text, String needle) {
        int count = 0;
        int index = text.indexOf(needle);
        while (index >= 0) {
            count++;
            index = text.indexOf(needle, index + needle.length());
        }
        return count;
    }

    private static void runBlocksCheck(PrintStream out) {
        int failures = 0;
        out.println("\n== 复合方块自检 ==");

        String text = "blocks:\n"
                + "  uniyaml:marble_slab:\n"
                + "    texture: minecraft:block/stone\n"
                + "    block_type: slab\n"
                + "  uniyaml:marble_plate:\n"
                + "    texture: minecraft:block/stone\n"
                + "    block_type: pressure_plate\n";
        var compiled = new com.uniyaml.core.ScriptCompiler(
                com.uniyaml.core.DirectiveRegistry.builtin())
                .compile(new com.uniyaml.core.SourceFile(java.nio.file.Path.of("b.yaml"), text));
        var diagnostics = new java.util.ArrayList<com.uniyaml.core.Diagnostic>();
        var generated = com.uniyaml.core.DatapackEmitter.emit(compiled.instructions(), diagnostics);

        String slabStates = generated.getOrDefault("assets/uniyaml/blockstates/marble_slab.json", "");
        failures += check(slabStates.contains("type=bottom") && slabStates.contains("type=top")
                && slabStates.contains("type=double"), "slab 生成三种变体", out);
        failures += check(generated.containsKey("assets/uniyaml/models/block/marble_slab_top.json")
                && generated.containsKey("assets/uniyaml/models/block/marble_slab_double.json"),
                "slab 顶部/双层模型", out);

        String plateStates = generated.getOrDefault(
                "assets/uniyaml/blockstates/marble_plate.json", "");
        failures += check(plateStates.contains("powered=false") && plateStates.contains("powered=true"),
                "pressure_plate 两种状态", out);

        String extra = "blocks:\n"
                + "  uniyaml:marble_stairs:\n    texture: minecraft:block/stone\n    block_type: stairs\n"
                + "  uniyaml:marble_fence:\n    texture: minecraft:block/stone\n    block_type: fence\n"
                + "  uniyaml:marble_wall:\n    texture: minecraft:block/stone\n    block_type: wall\n"
                + "  uniyaml:marble_button:\n    texture: minecraft:block/stone\n    block_type: button\n";
        var extraCompiled = new com.uniyaml.core.ScriptCompiler(
                com.uniyaml.core.DirectiveRegistry.builtin())
                .compile(new com.uniyaml.core.SourceFile(java.nio.file.Path.of("x.yaml"), extra));
        var extraGenerated = com.uniyaml.core.DatapackEmitter.emit(
                extraCompiled.instructions(), new java.util.ArrayList<>());

        String stairStates = extraGenerated.getOrDefault(
                "assets/uniyaml/blockstates/marble_stairs.json", "");
        failures += check(stairStates.contains("facing=east,half=bottom,shape=straight")
                && stairStates.contains("uniyaml:block/marble_stairs_inner")
                && !stairStates.contains("__"), "楼梯 40 个变体已套用", out);

        String fenceStates = extraGenerated.getOrDefault(
                "assets/uniyaml/blockstates/marble_fence.json", "");
        failures += check(fenceStates.contains("multipart")
                && fenceStates.contains("uniyaml:block/marble_fence_side")
                && !fenceStates.contains("__"), "栅栏 multipart 已套用", out);

        String wallStates = extraGenerated.getOrDefault(
                "assets/uniyaml/blockstates/marble_wall.json", "");
        failures += check(wallStates.contains("uniyaml:block/marble_wall_side_tall")
                && !wallStates.contains("__"), "墙 side_tall 已套用", out);

        String buttonStates = extraGenerated.getOrDefault(
                "assets/uniyaml/blockstates/marble_button.json", "");
        failures += check(buttonStates.contains("face=wall,facing=east,powered=true")
                && buttonStates.contains("uniyaml:block/marble_button_pressed")
                && !buttonStates.contains("__"), "按钮 24 个变体已套用", out);

        failures += check(countMatches(stairStates, "\"model\"") == 40, "楼梯变体数 40", out);
        failures += check(countMatches(buttonStates, "\"model\"") == 24, "按钮变体数 24", out);
        failures += check(countMatches(fenceStates, "\"apply\"") == 5, "栅栏 multipart 段数 5", out);
        failures += check(countMatches(wallStates, "\"apply\"") == 9, "墙 multipart 段数 9", out);

        String bad = "blocks:\n  uniyaml:marble_boiler:\n    texture: minecraft:block/stone\n"
                + "    block_type: boiler\n";
        var badCompiled = new com.uniyaml.core.ScriptCompiler(
                com.uniyaml.core.DirectiveRegistry.builtin())
                .compile(new com.uniyaml.core.SourceFile(java.nio.file.Path.of("s.yaml"), bad));
        failures += check(badCompiled.diagnostics().stream()
                        .anyMatch(d -> d.code().equals("UY002")),
                "未知 block_type 明确拒绝", out);

        if (failures > 0) {
            System.exit(1);
        }
    }
    private static void runRecipeTemplates(Path dir, PrintStream out) throws IOException {
        var all = com.uniyaml.core.contract.ContractLibrary.INSTANCE.all();
        if (all.isEmpty()) {
            out.println("没有可用的契约：先启动一次服务端（会写出 config/uniyaml/contracts），"
                    + "或用 --contracts-dir 指定目录");
            return;
        }
        StringBuilder index = new StringBuilder("# 自动生成的配方模板\n\n");
        int count = 0;
        for (var entry : all.entrySet()) {
            String type = entry.getKey();
            String relative = type.replace(':', '/') + ".yaml";
            Path file = dir.resolve(relative);
            Files.createDirectories(file.getParent());
            String recipeId = "uniyaml:template_" + type.replace(':', '_').replace('/', '_');
            Files.writeString(file, com.uniyaml.core.recipe.RecipeTemplateGenerator
                    .recipeYaml(type, recipeId, false), StandardCharsets.UTF_8);
            index.append("- `").append(type).append("` → `").append(relative)
                    .append("`（字段: ")
                    .append(String.join(", ", com.uniyaml.core.recipe.RecipeTemplateGenerator
                            .fieldNames(type)))
                    .append("）\n");
            count++;
        }
        Files.writeString(dir.resolve("index.md"), index.toString(), StandardCharsets.UTF_8);
        out.println("已生成 " + count + " 个配方模板到 " + dir);
    }

    private static void runScaffold(Path dir, PrintStream out) throws IOException {
        Files.createDirectories(dir);
        Path file = dir.resolve(com.uniyaml.core.ExampleScript.FILE_NAME);
        if (Files.exists(file)) {
            out.println("示例已存在，未覆盖: " + file);
            return;
        }
        Files.writeString(file, com.uniyaml.core.ExampleScript.content(), StandardCharsets.UTF_8);
        out.println("已生成示例脚本: " + file);
        out.println("下一步：把 result.count 从 1 改成 4，然后在游戏里执行 /uniyaml reload");
        out.println("离线检查：.\\tools\\lint.ps1 " + dir);
    }

    private static void runEventsMatrixCheck(PrintStream out) {
        int failures = 0;
        out.println("\n== 事件表自检 ==");

        var specs = com.uniyaml.core.event.EventRegistry.all();
        var known = java.util.Set.of("neoforge", "fabric", "forge");
        failures += check(specs.size() >= 30, "事件表至少 30 条（现在是 " + specs.size() + "）", out);

        var ids = new java.util.LinkedHashSet<String>();
        boolean unique = true;
        for (var spec : specs) {
            unique &= ids.add(spec.id());
        }
        failures += check(unique, "事件 id 不重复", out);

        failures += check(specs.stream().allMatch(spec ->
                        !spec.loaders().isEmpty() && known.containsAll(spec.loaders())),
                "每个事件至少一个加载器，且只写已知加载器", out);

        var placed = com.uniyaml.core.event.EventRegistry.get("block.placed").orElse(null);
        failures += check(placed != null && !placed.supports("fabric")
                        && placed.supports("neoforge") && placed.supports("forge"),
                "block.placed 不声称支持 Fabric（Fabric 没有放置回调）", out);

        for (String gap : java.util.List.of("item.crafted", "item.smelted", "block.farmland_trampled", "entity.spawned", "player.advancement", "chest.opened", "chest.closed", "item.picked_up", "item.dropped", "level.explosion")) {
            var spec = com.uniyaml.core.event.EventRegistry.get(gap).orElse(null);
            failures += check(spec != null && !spec.supports("fabric"),
                    gap + " 不声称支持 Fabric（Fabric 没有对应回调）", out);
        }
        for (String everywhere : java.util.List.of("block.left_clicked", "entity.death", "level.loaded", "level.unloaded", "player.dimension_changed", "server.stopping", "player.tick", "player.sleep")) {
            var spec = com.uniyaml.core.event.EventRegistry.get(everywhere).orElse(null);
            failures += check(spec != null && spec.supports("neoforge") && spec.supports("fabric")
                    && spec.supports("forge"), everywhere + " 三个加载器都声称支持", out);
        }
        var tick = com.uniyaml.core.event.EventRegistry.get("level.tick").orElse(null);
        failures += check(tick != null && tick.supports("neoforge") && tick.supports("fabric")
                        && tick.supports("forge"),
                "level.tick 三个加载器都声称支持", out);

        failures += check(specs.stream().allMatch(spec ->
                        spec.sampleValues().keySet().containsAll(spec.properties().stream()
                                .map(com.uniyaml.core.event.PropertySpec::name).toList())),
                "每个事件的样例值覆盖全部属性", out);

        var runFunction = com.uniyaml.core.event.ActionRegistry.get("run_function").orElse(null);
        failures += check(runFunction != null && runFunction.fieldNames().contains("id")
                        && runFunction.fieldNames().contains("store"),
                "run_function 有 id 和 store 字段", out);
        var runCommand = com.uniyaml.core.event.ActionRegistry.get("run_command").orElse(null);
        failures += check(runCommand != null && runCommand.fieldNames().contains("store"),
                "run_command 有 store 字段", out);

        if (failures == 0) {
            out.println("事件表自检: 全部通过（0 项失败，" + specs.size() + " 个事件）");
        } else {
            out.println("事件表自检: " + failures + " 项失败");
            System.exit(1);
        }
    }

    private static void runItemsPatchCheck(PrintStream out) {
        int failures = 0;
        out.println("\n== 物品补丁自检 ==");

        String script = String.join("\n",
                "items_patch:",
                "  minecraft:iron_sword:",
                "    max_damage: 800",
                "    rarity: rare",
                "    glint: true",
                "  \"#c:tools/swords\":",
                "    max_stack_size: 1",
                "  minecraft:golden_apple:",
                "    food:",
                "      nutrition: 8",
                "      saturation: 9",
                "      always_edible: true",
                "") + "\n";
        var compiled = compileYaml("patches.yaml", script);
        var diagnostics = new java.util.ArrayList<com.uniyaml.core.Diagnostic>();
        diagnostics.addAll(compiled.diagnostics());
        var patches = patchesOf(compiled.instructions());

        failures += check(patches.size() == 3, "三条补丁都被解析", out);
        var sword = patches.get("minecraft:iron_sword");
        failures += check(sword != null && Integer.valueOf(800).equals(sword.maxDamage())
                && "rare".equals(sword.rarity()) && Boolean.TRUE.equals(sword.glint()),
                "普通物品补丁的字段", out);
        var tag = patches.get("#c:tools/swords");
        failures += check(tag != null && tag.tag() && "c:tools/swords".equals(tag.id())
                && Integer.valueOf(1).equals(tag.maxStackSize()), "标签补丁去掉 # 并标记为 tag", out);
        var apple = patches.get("minecraft:golden_apple");
        failures += check(apple != null && apple.food() != null
                && apple.food().nutrition() == 8 && apple.food().alwaysEdible(),
                "food 块解析", out);
        failures += check(diagnostics.stream().noneMatch(com.uniyaml.core.Diagnostic::isError),
                "合法补丁不产生错误", out);

        String bad = String.join("\n",
                "items_patch:",
                "  Iron Sword:",
                "    max_damage: 10",
                "  minecraft:stone:",
                "    max_damge: 10",
                "  minecraft:dirt:",
                "    max_stack_size: 999",
                "  minecraft:diamond:",
                "    rarity: legendary",
                "  minecraft:stick:",
                "    # 什么也没写",
                "") + "\n";
        var badCompiled = compileYaml("bad-patches.yaml", bad);
        var badDiagnostics = new java.util.ArrayList<com.uniyaml.core.Diagnostic>();
        badDiagnostics.addAll(badCompiled.diagnostics());
        failures += check(hasCode(badDiagnostics, "UY150"), "非法物品 id 报 UY150", out);
        failures += check(hasCode(badDiagnostics, "UY002"), "字段拼错报 UY002", out);
        failures += check(hasCode(badDiagnostics, "UY151"), "越界与非法 rarity 报 UY151", out);
        failures += check(patchesOf(badCompiled.instructions()).size() == 0,
                "非法补丁不会被收进目录", out);

        if (failures == 0) {
            out.println("物品补丁自检: 全部通过（0 项失败）");
        } else {
            out.println("物品补丁自检: " + failures + " 项失败");
            System.exit(1);
        }
    }

    private static java.util.Map<String, com.uniyaml.core.content.ItemPatch> patchesOf(
            java.util.List<com.uniyaml.core.Instruction> instructions) {
        java.util.Map<String, com.uniyaml.core.content.ItemPatch> patches = new java.util.LinkedHashMap<>();
        for (var instruction : instructions) {
            if (!"items_patch".equals(instruction.directive())
                    || !(instruction.value() instanceof java.util.Map<?, ?> map)) {
                continue;
            }
            for (var entry : map.entrySet()) {
                if (entry.getValue() instanceof com.uniyaml.core.content.ItemPatch patch) {
                    patches.put(String.valueOf(entry.getKey()), patch);
                }
            }
        }
        return patches;
    }

    private static void runFunctionCheck(PrintStream out) {
        int failures = 0;
        out.println("\n== 函数求值自检 ==");

        var span = com.uniyaml.core.SourceSpan.point(java.nio.file.Path.of("functions.yaml"), 1, 1);
        var clean = new java.util.ArrayList<com.uniyaml.core.Diagnostic>();

        failures += check("AB".equals(evalCall("upper(\"ab\")", null, clean)), "upper 转大写", out);
        failures += check("700".equals(evalCall("pad(\"7\", 3, \"0\")", null, clean)), "pad 右侧补零", out);
        failures += check("a/b".equals(evalCall("replace(\"a_b\", \"_\", \"/\")", null, clean)),
                "replace 替换子串", out);
        failures += check("a+b".equals(evalCall("join([\"a\", \"b\"], \"+\")", null, clean)),
                "join 拼接列表", out);
        failures += check(Integer.valueOf(4).equals(evalCall("len(\"ruby\")", null, clean)),
                "len 返回整数", out);
        failures += check(clean.isEmpty(), "正常调用不产生诊断", out);

        Object ring = evalCall("ring(2, \"R\")", null, clean);
        failures += check(ring instanceof java.util.List<?> rows && rows.size() == 1
                        && "RRRRR\nR   R\nR   R\nR   R\nRRRRR".equals(rows.get(0)),
                "ring 生成 5x5 方环（一层）", out);
        Object plate = evalCall("plate(3, 2, \"C\")", null, clean);
        failures += check(plate instanceof java.util.List<?> cells && cells.size() == 1
                && "CCC\nCCC".equals(cells.get(0)), "plate 生成实心层", out);
        Object box = evalCall("box(3, 3, 3, \"C\")", null, clean);
        failures += check(box instanceof java.util.List<?> layers && layers.size() == 3
                && "CCC\nC C\nCCC".equals(layers.get(1)), "box 默认空心（中间层挖空）", out);
        Object repeat = evalCall("repeat(\"CCC\", 3)", null, clean);
        failures += check(repeat instanceof java.util.List<?> repeated && repeated.size() == 3,
                "repeat 重复同一层", out);

        var unknown = new java.util.ArrayList<com.uniyaml.core.Diagnostic>();
        evalCall("nope(1)", null, unknown);
        failures += check(hasCode(unknown, "UY140"), "未知函数报 UY140", out);

        var arity = new java.util.ArrayList<com.uniyaml.core.Diagnostic>();
        evalCall("upper()", null, arity);
        failures += check(hasCode(arity, "UY141"), "参数个数不对报 UY141", out);

        var range = new java.util.ArrayList<com.uniyaml.core.Diagnostic>();
        evalCall("ring(99, \"R\")", null, range);
        failures += check(hasCode(range, "UY141"), "参数越界报 UY141", out);

        var runtime = new java.util.ArrayList<com.uniyaml.core.Diagnostic>();
        evalCall("upper(player.name)", null, runtime);
        failures += check(hasCode(runtime, "UY142"), "运行期变量做参数报 UY142", out);

        var missing = new java.util.ArrayList<com.uniyaml.core.Diagnostic>();
        evalCall("upper(missing)", null, missing);
        failures += check(hasCode(missing, "UY113"), "未定义变量报 UY113", out);

        var inlineDiagnostics = new java.util.ArrayList<com.uniyaml.core.Diagnostic>();
        String inline = com.uniyaml.core.function.CallEvaluator.substituteInline(
                "uniyaml:${pad('7', 3, '0')}_dust", java.util.Map.of(), span, inlineDiagnostics);
        failures += check("uniyaml:700_dust".equals(inline), "调用嵌在字符串里会被替换", out);

        // 端到端：生成器的结果直接当作 layers 用。
        String script = String.join("\n",
                "structures:",
                "  uniyaml:rune_circle:",
                "    controller: uniyaml:core",
                "    layers:",
                "      - \"${ring(2, 'R')}\"",
                "    palette:",
                "      R: uniyaml:rune_stone",
                "      C: uniyaml:core",
                "    anchor: [0, 0, 0]",
                "  uniyaml:hollow_box:",
                "    controller: uniyaml:core",
                "    layers: \"${box(3, 2, 3, 'C')}\"",
                "    palette:",
                "      C: uniyaml:casing",
                "    anchor: [0, 0, 0]",
                "") + "\n";
        var compiled = compileYaml("generated-structures.yaml", script);
        var diagnostics = new java.util.ArrayList<com.uniyaml.core.Diagnostic>();
        diagnostics.addAll(compiled.diagnostics());
        var definitions = com.uniyaml.core.structure.StructureCatalog.build(
                compiled.instructions(), diagnostics);
        var circle = definitions.get("uniyaml:rune_circle");
        failures += check(circle != null && circle.sizeText().equals("5x1x5"),
                "生成器结果拼进 layers 列表", out);
        failures += check(circle != null
                        && circle.cell(2, 0, 2).kind() == com.uniyaml.core.structure.CellSpec.Kind.AIR,
                "ring 的中心是空气", out);
        var hollow = definitions.get("uniyaml:hollow_box");
        failures += check(hollow != null && hollow.sizeText().equals("3x2x3"),
                "整个 layers 也可以是一个调用", out);
        failures += check(diagnostics.stream().noneMatch(com.uniyaml.core.Diagnostic::isError),
                "生成出来的结构没有错误", out);

        if (failures == 0) {
            out.println("函数求值自检: 全部通过（0 项失败）");
        } else {
            out.println("函数求值自检: " + failures + " 项失败");
            System.exit(1);
        }
    }

    private static Object evalCall(String call, java.util.Map<String, Object> variables,
                                   java.util.List<com.uniyaml.core.Diagnostic> diagnostics) {
        return com.uniyaml.core.function.CallEvaluator.evaluateWhole(
                "${" + call + "}",
                variables == null ? java.util.Map.of() : variables,
                com.uniyaml.core.SourceSpan.point(java.nio.file.Path.of("functions.yaml"), 1, 1),
                diagnostics);
    }

    private static void runStructureCheck(PrintStream out) {
        int failures = 0;
        out.println("\n== 多方块结构自检 ==");

        // 3x1x3 的炉体：控制方块在锚点 (1,0,0)，中间一格必须是空气。
        String script = String.join("\n",
                "structures:",
                "  uniyaml:blast_stack:",
                "    controller: uniyaml:stack_core",
                "    layers:",
                "      - |",
                "        CXC",
                "        C C",
                "        CCC",
                "    palette:",
                "      C: uniyaml:fire_brick",
                "      X: uniyaml:stack_core",
                "    anchor: [1, 0, 0]",
                "") + "\n";
        var compiled = compileYaml("structures.yaml", script);
        var diagnostics = new java.util.ArrayList<com.uniyaml.core.Diagnostic>();
        diagnostics.addAll(compiled.diagnostics());
        var definitions = com.uniyaml.core.structure.StructureCatalog.build(
                compiled.instructions(), diagnostics);

        failures += check(definitions.containsKey("uniyaml:blast_stack"),
                "结构定义被编译进目录", out);
        var stack = definitions.get("uniyaml:blast_stack");
        if (stack != null) {
            failures += check(stack.sizeText().equals("3x1x3"), "层字符串解析成 3x1x3", out);
            failures += check(stack.anchorX() == 1 && stack.anchorY() == 0 && stack.anchorZ() == 0,
                    "anchor 按 [x, y, z] 生效", out);
            failures += check(stack.anchorCell().id().equals("uniyaml:stack_core"),
                    "锚点格就是控制方块", out);
            failures += check(stack.cell(1, 0, 1).kind() == com.uniyaml.core.structure.CellSpec.Kind.AIR,
                    "空格表示必须是空气", out);

            // 照图案搭一遍：锚点在世界 (0,0,0)。
            var world = new com.uniyaml.core.structure.StructureMatcher.FixedWorld(new java.util.HashMap<>());
            world.put(0, 0, 0, com.uniyaml.core.structure.BlockView.of("uniyaml:stack_core"));
            world.put(-1, 0, 0, com.uniyaml.core.structure.BlockView.of("uniyaml:fire_brick"));
            world.put(1, 0, 0, com.uniyaml.core.structure.BlockView.of("uniyaml:fire_brick"));
            world.put(-1, 0, 1, com.uniyaml.core.structure.BlockView.of("uniyaml:fire_brick"));
            world.put(1, 0, 1, com.uniyaml.core.structure.BlockView.of("uniyaml:fire_brick"));
            world.put(-1, 0, 2, com.uniyaml.core.structure.BlockView.of("uniyaml:fire_brick"));
            world.put(0, 0, 2, com.uniyaml.core.structure.BlockView.of("uniyaml:fire_brick"));
            world.put(1, 0, 2, com.uniyaml.core.structure.BlockView.of("uniyaml:fire_brick"));
            var pos = new com.uniyaml.core.structure.StructureMatcher.Pos(0, 0, 0);
            var match = com.uniyaml.core.structure.StructureMatcher.match(stack, pos, world);
            failures += check(match.matched(), "照图案搭出来能成形", out);
            failures += check(match.matched() && match.rotation() == 0 && !match.mirrored(),
                    "正放时判定为 0 度", out);

            world.put(0, 0, 1, com.uniyaml.core.structure.BlockView.of("uniyaml:fire_brick"));
            var blocked = com.uniyaml.core.structure.StructureMatcher.match(stack, pos, world);
            failures += check(!blocked.matched(), "该空的位置放了方块就不成形", out);
            failures += check(!blocked.matched() && !blocked.mismatches().isEmpty()
                            && blocked.mismatches().get(0).x() == 0
                            && blocked.mismatches().get(0).z() == 1,
                    "不匹配的位置精确到坐标", out);
        }

        // 旋转 / 镜像：Z 形图案（镜像后是 S 形，靠旋转得不到），坐标可以手算。
        String lever = String.join("\n",
                "structures:",
                "  uniyaml:lever:",
                "    controller: uniyaml:core",
                "    layers:",
                "      - |",
                "        XC.",
                "        .CC",
                "    palette: {C: uniyaml:wire, X: uniyaml:core}",
                "    anchor: [0, 0, 0]",
                "") + "\n";
        var leverCompiled = compileYaml("lever.yaml", lever);
        var leverDiagnostics = new java.util.ArrayList<com.uniyaml.core.Diagnostic>();
        var leverDefs = com.uniyaml.core.structure.StructureCatalog.build(
                leverCompiled.instructions(), leverDiagnostics);
        var leverDef = leverDefs.get("uniyaml:lever");
        failures += check(leverDef != null, "小图案也能解析", out);
        if (leverDef != null) {
            var pos = new com.uniyaml.core.structure.StructureMatcher.Pos(0, 0, 0);
            // 正放：C 在 (1,0)、(1,1)、(2,1)。
            var straight = new com.uniyaml.core.structure.StructureMatcher.FixedWorld(new java.util.HashMap<>());
            straight.put(0, 0, 0, com.uniyaml.core.structure.BlockView.of("uniyaml:core"));
            straight.put(1, 0, 0, com.uniyaml.core.structure.BlockView.of("uniyaml:wire"));
            straight.put(1, 0, 1, com.uniyaml.core.structure.BlockView.of("uniyaml:wire"));
            straight.put(2, 0, 1, com.uniyaml.core.structure.BlockView.of("uniyaml:wire"));
            var straightMatch = com.uniyaml.core.structure.StructureMatcher.match(leverDef, pos, straight);
            failures += check(straightMatch.matched() && straightMatch.rotation() == 0,
                    "正放判定为 0 度", out);
            // 旋转 90 度：(dx,dz) -> (-dz,dx)，C 落在 (0,1)、(-1,1)、(-1,2)。
            var turned = new com.uniyaml.core.structure.StructureMatcher.FixedWorld(new java.util.HashMap<>());
            turned.put(0, 0, 0, com.uniyaml.core.structure.BlockView.of("uniyaml:core"));
            turned.put(0, 0, 1, com.uniyaml.core.structure.BlockView.of("uniyaml:wire"));
            turned.put(-1, 0, 1, com.uniyaml.core.structure.BlockView.of("uniyaml:wire"));
            turned.put(-1, 0, 2, com.uniyaml.core.structure.BlockView.of("uniyaml:wire"));
            var turnedMatch = com.uniyaml.core.structure.StructureMatcher.match(leverDef, pos, turned);
            failures += check(turnedMatch.matched() && turnedMatch.rotation() == 1,
                    "旋转 90 度的摆法判定为 1", out);
            // 镜像：C 落在 (-1,0)、(-1,1)、(-2,1)，任何旋转都对不上，只能镜像。
            var mirrored = new com.uniyaml.core.structure.StructureMatcher.FixedWorld(new java.util.HashMap<>());
            mirrored.put(0, 0, 0, com.uniyaml.core.structure.BlockView.of("uniyaml:core"));
            mirrored.put(-1, 0, 0, com.uniyaml.core.structure.BlockView.of("uniyaml:wire"));
            mirrored.put(-1, 0, 1, com.uniyaml.core.structure.BlockView.of("uniyaml:wire"));
            mirrored.put(-2, 0, 1, com.uniyaml.core.structure.BlockView.of("uniyaml:wire"));
            var mirrorMatch = com.uniyaml.core.structure.StructureMatcher.match(leverDef, pos, mirrored);
            failures += check(mirrorMatch.matched() && mirrorMatch.mirrored(),
                    "镜像摆放也能成形（并报告 mirrored）", out);
        }

        // 标签与状态谓词。
        String glass = String.join("\n",
                "structures:",
                "  uniyaml:glass_box:",
                "    controller: uniyaml:core",
                "    layers: [\"XG\"]",
                "    palette:",
                "      X: uniyaml:core",
                "      G: {tag: \"c:glass_blocks\", states: {waterlogged: \"false\"}}",
                "    anchor: [0, 0, 0]",
                "") + "\n";
        var glassCompiled = compileYaml("glass.yaml", glass);
        var glassDefs = com.uniyaml.core.structure.StructureCatalog.build(
                glassCompiled.instructions(), new java.util.ArrayList<>());
        var glassDef = glassDefs.get("uniyaml:glass_box");
        failures += check(glassDef != null, "标签谓词能解析", out);
        if (glassDef != null) {
            var pos = new com.uniyaml.core.structure.StructureMatcher.Pos(0, 0, 0);
            String at = com.uniyaml.core.structure.StructureMatcher.FixedWorld.key(1, 0, 0);
            var accepted = new com.uniyaml.core.structure.StructureMatcher.FixedWorld(
                    new java.util.HashMap<>(java.util.Map.of(
                            com.uniyaml.core.structure.StructureMatcher.FixedWorld.key(0, 0, 0),
                            com.uniyaml.core.structure.BlockView.of("uniyaml:core"),
                            at, com.uniyaml.core.structure.BlockView.of("minecraft:glass",
                                    java.util.Map.of("waterlogged", "false")))),
                    java.util.Map.of(at, java.util.Set.of("c:glass_blocks")));
            failures += check(com.uniyaml.core.structure.StructureMatcher.match(glassDef, pos, accepted).matched(),
                    "标签 + 状态都符合才成形", out);
            var wrongState = new com.uniyaml.core.structure.StructureMatcher.FixedWorld(
                    new java.util.HashMap<>(java.util.Map.of(
                            com.uniyaml.core.structure.StructureMatcher.FixedWorld.key(0, 0, 0),
                            com.uniyaml.core.structure.BlockView.of("uniyaml:core"),
                            at, com.uniyaml.core.structure.BlockView.of("minecraft:glass",
                                    java.util.Map.of("waterlogged", "true")))),
                    java.util.Map.of(at, java.util.Set.of("c:glass_blocks")));
            failures += check(!com.uniyaml.core.structure.StructureMatcher.match(glassDef, pos, wrongState).matched(),
                    "状态不符就不成形", out);
            var wrongTag = new com.uniyaml.core.structure.StructureMatcher.FixedWorld(
                    new java.util.HashMap<>(java.util.Map.of(
                            com.uniyaml.core.structure.StructureMatcher.FixedWorld.key(0, 0, 0),
                            com.uniyaml.core.structure.BlockView.of("uniyaml:core"),
                            at, com.uniyaml.core.structure.BlockView.of("minecraft:dirt"))));
            failures += check(!com.uniyaml.core.structure.StructureMatcher.match(glassDef, pos, wrongTag).matched(),
                    "方块不在标签里就不成形", out);
        }

        // 校验与补丁/删除。
        String bad = String.join("\n",
                "structures:",
                "  uniyaml:ragged:",
                "    controller: uniyaml:core",
                "    layers: [\"CCC\", \"CC\"]",
                "    palette: {C: uniyaml:stone}",
                "  uniyaml:unknown_char:",
                "    controller: uniyaml:core",
                "    layers: [\"CQ\"]",
                "    palette: {C: uniyaml:stone}",
                "  uniyaml:unused:",
                "    controller: uniyaml:core",
                "    layers: [\"CC\"]",
                "    palette: {C: uniyaml:stone, Z: uniyaml:gold}",
                "  uniyaml:bad_anchor:",
                "    controller: uniyaml:core",
                "    layers: [\"CC\"]",
                "    palette: {C: uniyaml:stone}",
                "    anchor: [9, 0, 0]",
                "  uniyaml:anchor_mismatch:",
                "    controller: uniyaml:core",
                "    layers: [\"CC\"]",
                "    palette: {C: uniyaml:stone}",
                "    anchor: [0, 0, 0]",
                "structures_patch:",
                "  - id: uniyaml:missing",
                "    rotate: false",
                "") + "\n";
        var badCompiled = compileYaml("bad-structures.yaml", bad);
        var badDiagnostics = new java.util.ArrayList<com.uniyaml.core.Diagnostic>();
        badDiagnostics.addAll(badCompiled.diagnostics());
        com.uniyaml.core.structure.StructureCatalog.build(badCompiled.instructions(), badDiagnostics);
        failures += check(hasCode(badDiagnostics, "UY131"), "层宽不一致报 UY131", out);
        failures += check(hasCode(badDiagnostics, "UY132"), "图案字符没在 palette 里报 UY132", out);
        failures += check(hasCode(badDiagnostics, "UY133"), "palette 里没用到的字符报 UY133", out);
        failures += check(hasCode(badDiagnostics, "UY134"), "anchor 越界报 UY134", out);
        failures += check(hasCode(badDiagnostics, "UY136"), "补丁指向未知结构报 UY136", out);

        String patched = String.join("\n",
                "structures:",
                "  uniyaml:lever:",
                "    controller: uniyaml:core",
                "    layers: [\"XC\"]",
                "    palette: {C: uniyaml:wire, X: uniyaml:core}",
                "    anchor: [0, 0, 0]",
                "structures_patch:",
                "  - id: uniyaml:lever",
                "    palette: {C: uniyaml:gold_wire}",
                "") + "\n";
        var patchedCompiled = compileYaml("patched.yaml", patched);
        var patchedDefs = com.uniyaml.core.structure.StructureCatalog.build(
                patchedCompiled.instructions(), new java.util.ArrayList<>());
        var patchedDef = patchedDefs.get("uniyaml:lever");
        failures += check(patchedDef != null && patchedDef.cell(1, 0, 0).id().equals("uniyaml:gold_wire"),
                "补丁把 palette 改成了新方块", out);

        String removed = String.join("\n",
                "structures:",
                "  uniyaml:lever:",
                "    controller: uniyaml:core",
                "    layers: [\"XC\"]",
                "    palette: {C: uniyaml:wire, X: uniyaml:core}",
                "    anchor: [0, 0, 0]",
                "structures_remove: [uniyaml:lever]",
                "") + "\n";
        var removedCompiled = compileYaml("removed.yaml", removed);
        var removedDefs = com.uniyaml.core.structure.StructureCatalog.build(
                removedCompiled.instructions(), new java.util.ArrayList<>());
        failures += check(!removedDefs.containsKey("uniyaml:lever"), "structures_remove 删掉了定义", out);

        if (failures == 0) {
            out.println("多方块结构自检: 全部通过（0 项失败）");
        } else {
            out.println("多方块结构自检: " + failures + " 项失败");
        }
        if (failures > 0) {
            System.exit(1);
        }
    }

    private static void runDiagCheck(PrintStream out) {
        int failures = 0;
        out.println("\n== 诊断正确性自检 ==");

        var bom = compileYaml("bom.yaml", "\uFEFFlog: \"ok\"\n");
        failures += check(!hasCode(bom.diagnostics(), "UY001"), "UTF-8 BOM 不产生未知指令", out);

        com.uniyaml.core.registry.RegistrySnapshot.INSTANCE.restore(
                java.util.Set.of("minecraft:stone", "minecraft:stick"),
                java.util.Set.of(), java.util.Set.of("c:ingots"), java.util.Set.of());
        com.uniyaml.core.registry.DeclaredIds.INSTANCE.clear();
        com.uniyaml.core.recipe.RecipeSpans.INSTANCE.clear();

        String declared = String.join("\n",
                "items:",
                "  uniyaml:brand_new:",
                "    texture: minecraft:item/stick",
                "tags:",
                "  item:",
                "    uniyaml:new_tag:",
                "      add: [minecraft:stone]",
                "recipes:",
                "  uniyaml:declared_use:",
                "    type: minecraft:crafting_shapeless",
                "    ingredients: [uniyaml:brand_new, \"#uniyaml:new_tag\"]",
                "    result: {id: minecraft:stone}",
                "") + "\n";
        var declaredRead = com.uniyaml.core.YamlReader.read(
                new com.uniyaml.core.SourceFile(java.nio.file.Path.of("declared.yaml"), declared));
        if (declaredRead.root() instanceof com.uniyaml.core.YamlMap map) {
            com.uniyaml.core.registry.DeclaredIds.INSTANCE.addFrom(map);
        }
        var declaredCompiled = compileYaml("declared.yaml", declared);
        var declaredEmit = new java.util.ArrayList<com.uniyaml.core.Diagnostic>();
        com.uniyaml.core.DatapackEmitter.emit(declaredCompiled.instructions(), declaredEmit);
        var declaredAll = new java.util.ArrayList<>(declaredCompiled.diagnostics());
        declaredAll.addAll(declaredEmit);
        failures += check(declaredAll.stream().noneMatch(d ->
                        d.code().equals("UY040") || d.code().equals("UY041")),
                "同一文件声明的物品/标签不误报", out);

        String typo = String.join("\n",
                "recipes:",
                "  uniyaml:typo:",
                "    type: minecraft:crafting_shapeless",
                "    ingredients: [minecraft:ston]",
                "    result: {id: minecraft:stick}",
                "") + "\n";
        var typoDiag = compileYaml("typo.yaml", typo).diagnostics().stream()
                .filter(d -> d.code().equals("UY040")).findFirst().orElse(null);
        failures += check(typoDiag != null && typoDiag.span().startLine() == 4,
                "UY040 定位到值所在行（不是配方标题）", out);

        var baseline = java.util.List.of(entry("minecraft:stone_from_smelting", "minecraft:smelting",
                java.util.List.of("minecraft:cobblestone"), java.util.List.of("minecraft:stone")));
        String cycle = String.join("\n",
                "recipes:",
                "  uniyaml:parity_cycle:",
                "    type: minecraft:crafting_shapeless",
                "    ingredients: [minecraft:stone]",
                "    result: {id: minecraft:cobblestone}",
                "") + "\n";
        var cycleCompiled = compileYaml("cycle.yaml", cycle);
        var cycleEmit = new java.util.ArrayList<com.uniyaml.core.Diagnostic>();
        var cycleGenerated = com.uniyaml.core.DatapackEmitter.emit(
                cycleCompiled.instructions(), cycleEmit);
        var cycleDiag = com.uniyaml.core.topology.TopologyAnalyzer.analyze(baseline,
                        com.uniyaml.core.topology.RecipeGraphEntries.fromPack(cycleGenerated),
                        java.util.List.of(), anchor("cycle.yaml"),
                        com.uniyaml.core.topology.TopologyConfig.empty())
                .stream().filter(d -> d.code().equals("UY043")).findFirst().orElse(null);
        failures += check(cycleDiag != null && cycleDiag.span().startLine() == 2,
                "新增环报 UY043 且挂在配方行", out);

        var baselineCycle = java.util.List.of(
                entry("minecraft:stone_from_smelting", "minecraft:smelting",
                        java.util.List.of("minecraft:cobblestone"), java.util.List.of("minecraft:stone")),
                entry("minecraft:cobble_from_stone", "minecraft:crafting",
                        java.util.List.of("minecraft:stone"), java.util.List.of("minecraft:cobblestone")));
        String unrelated = String.join("\n",
                "recipes:",
                "  uniyaml:unrelated:",
                "    type: minecraft:crafting_shapeless",
                "    ingredients: [minecraft:dirt]",
                "    result: {id: minecraft:stick}",
                "") + "\n";
        var unrelatedCompiled = compileYaml("unrelated.yaml", unrelated);
        var unrelatedEmit = new java.util.ArrayList<com.uniyaml.core.Diagnostic>();
        var unrelatedGenerated = com.uniyaml.core.DatapackEmitter.emit(
                unrelatedCompiled.instructions(), unrelatedEmit);
        var unrelatedTopo = com.uniyaml.core.topology.TopologyAnalyzer.analyze(baselineCycle,
                com.uniyaml.core.topology.RecipeGraphEntries.fromPack(unrelatedGenerated),
                java.util.List.of(), anchor("unrelated.yaml"),
                com.uniyaml.core.topology.TopologyConfig.empty());
        failures += check(noCode(unrelatedTopo, "UY043"), "基线已有的环不重复报", out);

        var torchBaseline = java.util.List.of(entry("minecraft:torch", "minecraft:crafting",
                java.util.List.of("minecraft:coal", "minecraft:stick"),
                java.util.List.of("minecraft:torch")));
        var removeCompiled = compileYaml("remove.yaml", "recipe_remove:\n  - id: minecraft:torch\n");
        var removeTopo = com.uniyaml.core.topology.TopologyAnalyzer.analyze(torchBaseline,
                java.util.List.of(), filtersFrom(removeCompiled.instructions()),
                anchor("remove.yaml"), com.uniyaml.core.topology.TopologyConfig.empty());
        failures += check(!noCode(removeTopo, "UY042"), "删除唯一来源报 UY042", out);

        String readd = String.join("\n",
                "recipe_remove:",
                "  - id: minecraft:torch",
                "recipes:",
                "  uniyaml:torch_again:",
                "    type: minecraft:crafting_shapeless",
                "    ingredients: [minecraft:coal, minecraft:stick]",
                "    result: {id: minecraft:torch}",
                "") + "\n";
        var readdCompiled = compileYaml("readd.yaml", readd);
        var readdEmit = new java.util.ArrayList<com.uniyaml.core.Diagnostic>();
        var readdGenerated = com.uniyaml.core.DatapackEmitter.emit(
                readdCompiled.instructions(), readdEmit);
        var readdTopo = com.uniyaml.core.topology.TopologyAnalyzer.analyze(torchBaseline,
                com.uniyaml.core.topology.RecipeGraphEntries.fromPack(readdGenerated),
                filtersFrom(readdCompiled.instructions()), anchor("readd.yaml"),
                com.uniyaml.core.topology.TopologyConfig.empty());
        failures += check(noCode(readdTopo, "UY042"), "有替代来源时不报 UY042", out);

        com.uniyaml.core.registry.RegistrySnapshot.INSTANCE.clear();
        com.uniyaml.core.registry.DeclaredIds.INSTANCE.clear();
        com.uniyaml.core.recipe.RecipeSpans.INSTANCE.clear();

        if (failures > 0) {
            System.exit(1);
        }
    }

    private static com.uniyaml.core.recipe.RecipeGraph.Entry entry(String id, String type,
                                                                  java.util.List<String> inputs,
                                                                  java.util.List<String> outputs) {
        return new com.uniyaml.core.recipe.RecipeGraph.Entry(id, type, inputs, outputs, false);
    }

    private static com.uniyaml.core.SourceSpan anchor(String name) {
        return new com.uniyaml.core.SourceSpan(java.nio.file.Path.of(name), 1, 1, 1, 1);
    }

    private static boolean noCode(java.util.List<com.uniyaml.core.Diagnostic> diagnostics, String code) {
        return diagnostics.stream().noneMatch(diagnostic -> diagnostic.code().equals(code));
    }

    private static void runAdvancementCheck(PrintStream out) {
        int failures = 0;
        String yaml = "advancement:\n  uniyaml:root:\n    title: 红宝石\n"
                + "    description: 获得一颗红宝石\n    icon: uniyaml:ruby\n"
                + "    criteria:\n      has_ruby:\n"
                + "        trigger: minecraft:inventory_changed\n"
                + "    rewards: {experience: 10}\n";
        var compiled = new com.uniyaml.core.ScriptCompiler(
                com.uniyaml.core.DirectiveRegistry.builtin())
                .compile(new com.uniyaml.core.SourceFile(java.nio.file.Path.of("a.yaml"), yaml));
        var files = com.uniyaml.core.DatapackEmitter.emit(compiled.instructions(),
                new java.util.ArrayList<>());
        String json = files.getOrDefault("data/uniyaml/advancement/root.json", "");
        failures += check(json.contains("\"title\"") && json.contains("uniyaml:ruby")
                        && json.contains("has_ruby") && json.contains("experience"),
                "进度 JSON（display/criteria/rewards）", out);

        String bad = "advancement:\n  uniyaml:bad:\n    title: 坏\n"
                + "    criteria: {x: {trigger: minecraft:inventory_changed}}\n";
        var badCompiled = new com.uniyaml.core.ScriptCompiler(
                com.uniyaml.core.DirectiveRegistry.builtin())
                .compile(new com.uniyaml.core.SourceFile(java.nio.file.Path.of("b.yaml"), bad));
        failures += check(badCompiled.diagnostics().stream()
                        .anyMatch(d -> d.code().equals("UY100")),
                "缺 icon 报 UY100", out);

        if (failures > 0) {
            System.exit(1);
        }
    }

    private static void runLootCheck(PrintStream out) {
        int failures = 0;
        out.println("\n== 战利品表自检 ==");

        String script = String.join("\n",
                "loot:",
                "  uniyaml:ruby_ore:",
                "    drops:",
                "      - item: uniyaml:ruby",
                "        count: 1..3",
                "        fortune: true",
                "        no_silk_touch: true",
                "      - item: uniyaml:ruby_ore",
                "        silk_touch_only: true",
                "        explosion_decay: false",
                "  uniyaml:chests/cache:",
                "    table:",
                "      type: minecraft:chest",
                "      pools: []",
                "") + "\n";

        var compiled = compileYaml("loot.yaml", script);
        var diagnostics = new java.util.ArrayList<com.uniyaml.core.Diagnostic>();
        var generated = com.uniyaml.core.DatapackEmitter.emit(compiled.instructions(), diagnostics);

        String block = generated.getOrDefault("data/uniyaml/loot_table/blocks/ruby_ore.json", "");
        String chest = generated.getOrDefault("data/uniyaml/loot_table/chests/cache.json", "");

        failures += check(!block.isEmpty(), "方块掉落路径 loot_table/blocks/ruby_ore.json", out);
        failures += check(!chest.isEmpty(), "带 `/` 的 id 直接当表路径", out);
        failures += check(block.contains("\"type\": \"minecraft:block\"")
                && block.contains("\"random_sequence\": \"uniyaml:ruby_ore\""), "表头与 random_sequence", out);
        failures += check(block.contains("\"function\": \"minecraft:set_count\"")
                && block.contains("\"type\": \"minecraft:uniform\"")
                && block.contains("\"min\": 1") && block.contains("\"max\": 3"), "count 区间编译成 uniform", out);
        failures += check(block.contains("\"function\": \"minecraft:apply_bonus\"")
                && block.contains("\"enchantment\": \"minecraft:fortune\""), "fortune 转 apply_bonus", out);
        failures += check(block.contains("\"enchantments\": \"minecraft:silk_touch\"")
                && block.contains("\"condition\": \"minecraft:inverted\""), "精准采集及其取反条件", out);
        failures += check(countMatches(block, "\"minecraft:explosion_decay\"") == 1,
                "explosion_decay 逐条可控（只出现 1 次）", out);
        failures += check(chest.contains("\"type\": \"minecraft:chest\""), "table 原样透传", out);

        var again = com.uniyaml.core.DatapackEmitter.emit(
                compileYaml("loot.yaml", script).instructions(), new java.util.ArrayList<>());
        failures += check(again.equals(generated), "两次编译产物逐字节一致", out);

        String bad = String.join("\n",
                "loot:",
                "  uniyaml:both:",
                "    drops: []",
                "    table: {type: minecraft:chest}",
                "  uniyaml:mixed:",
                "    drops:",
                "      - item: uniyaml:ruby",
                "        tag: c:gems",
                "  uniyaml:bad_count:",
                "    drops:",
                "      - item: uniyaml:ruby",
                "        count: -1",
                "  uniyaml:typo:",
                "    drops:",
                "      - item: uniyaml:ruby",
                "        fortunez: true",
                "") + "\n";
        var badCompiled = compileYaml("bad-loot.yaml", bad);
        var badDiagnostics = new java.util.ArrayList<com.uniyaml.core.Diagnostic>();
        var badGenerated = com.uniyaml.core.DatapackEmitter.emit(
                badCompiled.instructions(), badDiagnostics);

        java.util.List<com.uniyaml.core.Diagnostic> all = new java.util.ArrayList<>(badCompiled.diagnostics());
        all.addAll(badDiagnostics);
        failures += check(hasCode(all, "UY071"), "drops 与 table 混用报 UY071", out);
        failures += check(hasCode(all, "UY072"), "item 与 tag 混用报 UY072", out);
        failures += check(hasCode(all, "UY073"), "count 为负报 UY073", out);
        failures += check(hasCode(all, "UY002"), "未知掉落字段报 UY002", out);
        failures += check(!badGenerated.containsKey("data/uniyaml/loot_table/blocks/typo.json"),
                "有错误的表整张不产出", out);

        if (failures > 0) {
            System.exit(1);
        }
    }

    private static void runWorldgenCheck(PrintStream out) {
        int failures = 0;
        out.println("\n== 世界生成自检 ==");

        String script = String.join("\n",
                "worldgen:",
                "  uniyaml:ruby_ore:",
                "    ore:",
                "      block: uniyaml:ruby_ore",
                "      size: 9",
                "      count: 4",
                "      height: {min: -16, max: 48}",
                "      targets:",
                "        - stone_ore_replaceables",
                "        - {tag: deepslate_ore_replaceables, block: uniyaml:deepslate_ruby_ore}",
                "      biomes: \"#minecraft:is_overworld\"",
                "  uniyaml:nether_ruby:",
                "    ore:",
                "      block: uniyaml:ruby_ore",
                "      size: 4",
                "      count: 1",
                "      height: {type: minecraft:trapezoid, min_inclusive: {above_bottom: -64},"
                        + " max_inclusive: {above_bottom: 0}}",
                "      biomes: false",
                "") + "\n";

        var compiled = compileYaml("worldgen.yaml", script);
        var generated = com.uniyaml.core.DatapackEmitter.emit(
                compiled.instructions(), new java.util.ArrayList<>());

        String configured = generated.getOrDefault(
                "data/uniyaml/worldgen/configured_feature/ruby_ore.json", "");
        String placed = generated.getOrDefault(
                "data/uniyaml/worldgen/placed_feature/ruby_ore.json", "");
        String modifier = generated.getOrDefault(
                "data/uniyaml/worldgen/biome_modifier/ruby_ore.json", "");

        failures += check(!configured.isEmpty() && !placed.isEmpty() && !modifier.isEmpty(),
                "一次生成三份文件", out);
        failures += check(configured.contains("\"type\": \"minecraft:ore\"")
                && configured.contains("\"size\": 9")
                && configured.contains("\"Name\": \"uniyaml:ruby_ore\"")
                && configured.contains("\"Name\": \"uniyaml:deepslate_ruby_ore\""),
                "configured_feature 的矿石与深板岩变体", out);
        failures += check(configured.contains("\"predicate_type\": \"minecraft:tag_match\"")
                && configured.contains("\"tag\": \"minecraft:stone_ore_replaceables\""),
                "替换目标用方块标签", out);
        failures += check(placed.contains("\"type\": \"minecraft:count\"")
                && placed.contains("\"count\": 4")
                && placed.contains("\"type\": \"minecraft:in_square\"")
                && placed.contains("\"type\": \"minecraft:height_range\"")
                && placed.contains("\"type\": \"minecraft:uniform\"")
                && placed.contains("\"absolute\": -16"), "placed_feature 的放置顺序与高度", out);
        failures += check(modifier.contains("\"type\": \"neoforge:add_features\"")
                && modifier.contains("\"biomes\": \"#minecraft:is_overworld\"")
                && modifier.contains("\"step\": \"underground_ores\""), "biome_modifier 接线", out);

        String netherModifier = generated.getOrDefault(
                "data/uniyaml/worldgen/biome_modifier/nether_ruby.json", "");
        failures += check(netherModifier.isEmpty(), "biomes: false 时不生成 biome_modifier", out);
        String netherPlaced = generated.getOrDefault(
                "data/uniyaml/worldgen/placed_feature/nether_ruby.json", "");
        failures += check(netherPlaced.contains("\"type\": \"minecraft:trapezoid\"")
                && netherPlaced.contains("\"above_bottom\": -64"), "完整 height 提供器原样透传", out);

        String bad = String.join("\n",
                "worldgen:",
                "  uniyaml:no_block:",
                "    ore:",
                "      size: 4",
                "  uniyaml:bad_step:",
                "    ore:",
                "      block: uniyaml:ruby_ore",
                "      height: {min: 0, max: 10}",
                "      step: underground_orez",
                "  uniyaml:bad_height:",
                "    ore:",
                "      block: uniyaml:ruby_ore",
                "      height: {min: 20, max: 10}",
                "  uniyaml:typo:",
                "    ore:",
                "      block: uniyaml:ruby_ore",
                "      height: {min: 0, max: 10}",
                "      sise: 3",
                "") + "\n";
        var badCompiled = compileYaml("bad-worldgen.yaml", bad);
        failures += check(hasCode(badCompiled.diagnostics(), "UY082"), "缺少 block 报 UY082", out);
        failures += check(hasCode(badCompiled.diagnostics(), "UY084"), "step 拼错报 UY084", out);
        failures += check(hasCode(badCompiled.diagnostics(), "UY083"), "height min > max 报 UY083", out);
        failures += check(hasCode(badCompiled.diagnostics(), "UY002"), "未知 ore 字段报 UY002", out);

        if (failures > 0) {
            System.exit(1);
        }
    }

    private static com.uniyaml.core.CompiledScript compileYaml(String name, String text) {
        return new com.uniyaml.core.ScriptCompiler(com.uniyaml.core.DirectiveRegistry.builtin())
                .compile(new com.uniyaml.core.SourceFile(java.nio.file.Path.of(name), text));
    }

    private static boolean hasCode(java.util.List<com.uniyaml.core.Diagnostic> diagnostics, String code) {
        return diagnostics.stream().anyMatch(diagnostic -> diagnostic.code().equals(code));
    }

    private static void runTagsCheck(PrintStream out) {
        int failures = 0;
        out.println("\n== 标签自检 ==");

        String add = "tags:\n  item:\n    c:gems:\n      add: [minecraft:diamond, minecraft:emerald]\n";
        var addCompiled = new com.uniyaml.core.ScriptCompiler(
                com.uniyaml.core.DirectiveRegistry.builtin())
                .compile(new com.uniyaml.core.SourceFile(java.nio.file.Path.of("a.yaml"), add));
        var addDefs = new java.util.ArrayList<com.uniyaml.core.tags.TagCollector.TagDef>();
        for (var instruction : addCompiled.instructions()) {
            if ("tags".equals(instruction.directive())
                    && instruction.value() instanceof java.util.List<?> list) {
                for (Object item : list) {
                    if (item instanceof com.uniyaml.core.tags.TagCollector.TagDef def) {
                        addDefs.add(def);
                    }
                }
            }
        }
        var emitted = com.uniyaml.core.tags.TagCollector.emit(addDefs,
                new java.util.ArrayList<>());
        String json = emitted.values().stream().findFirst().orElse("");
        failures += check(emitted.containsKey("data/c/tags/item/gems.json")
                && json.contains("minecraft:diamond") && json.contains("minecraft:emerald")
                && json.contains("\"replace\": false"), "标签追加生成正确", out);

        String replace = "tags:\n  item:\n    c:gems:\n      replace: true\n      add: [\"#c:ingots\"]\n";
        var replaceCompiled = new com.uniyaml.core.ScriptCompiler(
                com.uniyaml.core.DirectiveRegistry.builtin())
                .compile(new com.uniyaml.core.SourceFile(java.nio.file.Path.of("r.yaml"), replace));
        var replaceDefs = new java.util.ArrayList<com.uniyaml.core.tags.TagCollector.TagDef>();
        for (var instruction : replaceCompiled.instructions()) {
            if ("tags".equals(instruction.directive())
                    && instruction.value() instanceof java.util.List<?> list) {
                for (Object item : list) {
                    if (item instanceof com.uniyaml.core.tags.TagCollector.TagDef def) {
                        replaceDefs.add(def);
                    }
                }
            }
        }
        var replaceJson = com.uniyaml.core.tags.TagCollector.emit(replaceDefs,
                new java.util.ArrayList<>()).values().stream().findFirst().orElse("");
        failures += check(replaceJson.contains("\"replace\": true")
                && replaceJson.contains("#c:ingots"), "replace: true 与标签嵌套", out);

        String remove = "tags:\n  item:\n    c:gems:\n      remove: [minecraft:diamond]\n";
        var removeCompiled = new com.uniyaml.core.ScriptCompiler(
                com.uniyaml.core.DirectiveRegistry.builtin())
                .compile(new com.uniyaml.core.SourceFile(java.nio.file.Path.of("d.yaml"), remove));
        java.util.List<com.uniyaml.core.tags.TagCollector.TagDef> removeDefs =
                new java.util.ArrayList<>();
        for (var instruction : removeCompiled.instructions()) {
            if ("tags".equals(instruction.directive())
                    && instruction.value() instanceof java.util.List<?> list) {
                for (Object item : list) {
                    if (item instanceof com.uniyaml.core.tags.TagCollector.TagDef def) {
                        removeDefs.add(def);
                    }
                }
            }
        }
        var noSnapshot = new java.util.ArrayList<com.uniyaml.core.Diagnostic>();
        com.uniyaml.core.tags.TagCollector.emit(removeDefs, noSnapshot);
        failures += check(noSnapshot.stream().anyMatch(d -> d.code().equals("UY058")),
                "没有快照时 remove 明确报错", out);

        com.uniyaml.core.registry.RegistrySnapshot.INSTANCE.restoreTagContents(
                java.util.Map.of("c:gems",
                        java.util.List.of("minecraft:diamond", "minecraft:emerald")),
                java.util.Map.of());
        var withSnapshot = new java.util.ArrayList<com.uniyaml.core.Diagnostic>();
        var removedFiles = com.uniyaml.core.tags.TagCollector.emit(removeDefs, withSnapshot);
        String removedJson = removedFiles.values().stream().findFirst().orElse("");
        failures += check(removedJson.contains("minecraft:emerald")
                        && !removedJson.contains("minecraft:diamond")
                        && removedJson.contains("\"replace\": true"),
                "remove 基于快照删除条目", out);
        com.uniyaml.core.registry.RegistrySnapshot.INSTANCE.restoreTagContents(
                java.util.Map.of(), java.util.Map.of());

        if (failures > 0) {
            System.exit(1);
        }
    }
    private static java.util.List<com.uniyaml.core.patch.RecipePatch> patchesFrom(
            java.util.List<com.uniyaml.core.Instruction> instructions) {
        java.util.List<com.uniyaml.core.patch.RecipePatch> patches = new java.util.ArrayList<>();
        for (com.uniyaml.core.Instruction instruction : instructions) {
            if ("recipes_patch".equals(instruction.directive())
                    && instruction.value() instanceof java.util.List<?> list) {
                for (Object item : list) {
                    if (item instanceof com.uniyaml.core.patch.RecipePatch patch) {
                        patches.add(patch);
                    }
                }
            }
        }
        return patches;
    }

    private static void runPatchCheck(PrintStream out) {
        int failures = 0;
        out.println("\n== 配方补丁自检 ==");

        String text = "recipes_patch:\n"
                + "  - match: {type: minecraft:smelting}\n"
                + "    replace_input: {from: minecraft:iron_ore, to: minecraft:copper_ore}\n"
                + "    replace_output: {from: minecraft:iron_ingot, to: minecraft:copper_ingot}\n";
        var compiled = new com.uniyaml.core.ScriptCompiler(
                com.uniyaml.core.DirectiveRegistry.builtin())
                .compile(new com.uniyaml.core.SourceFile(java.nio.file.Path.of("p.yaml"), text));
        var patches = patchesFrom(compiled.instructions());
        failures += check(patches.size() == 1, "解析出 1 条补丁", out);

        var json = new java.util.LinkedHashMap<String, Object>();
        json.put("type", "minecraft:smelting");
        json.put("ingredient", java.util.Map.of("item", "minecraft:iron_ore"));
        json.put("result", java.util.Map.of("id", "minecraft:iron_ingot"));
        var patched = patches.isEmpty() ? json : patches.get(0).apply(json);
        String serialized = com.uniyaml.core.JsonCanonical.write(patched);
        failures += check(serialized.contains("copper_ore") && serialized.contains("copper_ingot")
                && !serialized.contains("iron_ore") && !serialized.contains("iron_ingot"),
                "输入与产物都被替换", out);

        try {
            var baseline = java.nio.file.Files.createTempFile("uniyaml-baseline", ".json");
            String baselineJson = "{\"recipes\":[{\"id\":\"minecraft:iron_ingot_from_smelting\","
                    + "\"type\":\"minecraft:smelting\",\"inputs\":[\"minecraft:iron_ore\"],"
                    + "\"outputs\":[\"minecraft:iron_ingot\"],\"jsonText\":\""
                    + "{\\\"type\\\":\\\"minecraft:smelting\\\",\\\"ingredient\\\":{\\\"item\\\":\\\"minecraft:iron_ore\\\"},"
                    + "\\\"result\\\":{\\\"id\\\":\\\"minecraft:iron_ingot\\\"}}\"}]}";
            java.nio.file.Files.writeString(baseline, baselineJson);
            var diagnostics = new java.util.ArrayList<com.uniyaml.core.Diagnostic>();
            var emitted = com.uniyaml.core.patch.RecipePatcher.apply(
                    baseline, patches, diagnostics);
            failures += check(emitted.size() == 1
                    && emitted.keySet().iterator().next()
                            .equals("data/minecraft/recipe/iron_ingot_from_smelting.json"),
                    "按原 id 产出覆盖文件", out);
            failures += check(emitted.values().iterator().next().contains("copper_ore"),
                    "覆盖文件内容已替换", out);
            java.nio.file.Files.deleteIfExists(baseline);
        } catch (Exception e) {
            failures += check(false, "补丁自检异常: " + e.getMessage(), out);
        }

        if (failures > 0) {
            System.exit(1);
        }
    }
    private static java.util.List<com.uniyaml.core.assertion.Assertion> assertionsFrom(
            java.util.List<com.uniyaml.core.Instruction> instructions) {
        java.util.List<com.uniyaml.core.assertion.Assertion> assertions = new java.util.ArrayList<>();
        for (com.uniyaml.core.Instruction instruction : instructions) {
            if ("assert".equals(instruction.directive())
                    && instruction.value() instanceof java.util.List<?> list) {
                for (Object item : list) {
                    if (item instanceof com.uniyaml.core.assertion.Assertion assertion) {
                        assertions.add(assertion);
                    }
                }
            }
        }
        return assertions;
    }

    private static void runAssertCheck(PrintStream out) {
        int failures = 0;
        out.println("\n== 断言自检 ==");
        var span = new com.uniyaml.core.SourceSpan(java.nio.file.Path.of("a.yaml"), 1, 1, 1, 1);

        var entries = java.util.List.of(
                new com.uniyaml.core.recipe.RecipeGraph.Entry("r1", "t",
                        java.util.List.of("minecraft:iron_ore"), java.util.List.of("minecraft:iron_ingot")));

        var failing = java.util.List.of(new com.uniyaml.core.assertion.Assertion(
                "no_recipe_outputs", java.util.List.of("minecraft:iron_ingot"),
                java.util.List.of(), java.util.List.of(), span));
        failures += check(com.uniyaml.core.assertion.AssertionChecker
                        .check(failing, entries, java.util.Map.of()).stream()
                        .anyMatch(d -> d.code().equals("UY050")),
                "no_recipe_outputs 能发现违规产物", out);

        var passing = java.util.List.of(new com.uniyaml.core.assertion.Assertion(
                "no_recipe_outputs", java.util.List.of("minecraft:torch"),
                java.util.List.of(), java.util.List.of(), span));
        failures += check(com.uniyaml.core.assertion.AssertionChecker
                        .check(passing, entries, java.util.Map.of()).isEmpty(),
                "no_recipe_outputs 对合法集合不报错", out);

        var langMissing = java.util.List.of(new com.uniyaml.core.assertion.Assertion(
                "every_item_has_lang", java.util.List.of(),
                java.util.List.of("zh_cn"), java.util.List.of(), span));
        failures += check(com.uniyaml.core.assertion.AssertionChecker
                        .check(langMissing, entries, java.util.Map.of()).stream()
                        .anyMatch(d -> d.code().equals("UY050")),
                "every_item_has_lang 缺语言时报错", out);

        var langGenerated = new java.util.LinkedHashMap<String, String>();
        langGenerated.put("assets/uniyaml/models/item/ruby.json", "{}");
        langGenerated.put("assets/uniyaml/lang/zh_cn.json", "{\"item.uniyaml.ruby\": \"红宝石\"}");
        failures += check(com.uniyaml.core.assertion.AssertionChecker
                        .check(langMissing, entries, langGenerated).isEmpty(),
                "every_item_has_lang 完整时通过", out);

        var cycleAssert = java.util.List.of(new com.uniyaml.core.assertion.Assertion(
                "no_cycle_outside", java.util.List.of(), java.util.List.of(),
                java.util.List.of(), span));
        var cycleEntries = java.util.List.of(
                new com.uniyaml.core.recipe.RecipeGraph.Entry("r1", "t",
                        java.util.List.of("A"), java.util.List.of("B")),
                new com.uniyaml.core.recipe.RecipeGraph.Entry("r2", "t",
                        java.util.List.of("B"), java.util.List.of("A")));
        failures += check(com.uniyaml.core.assertion.AssertionChecker
                        .check(cycleAssert, cycleEntries, java.util.Map.of()).stream()
                        .anyMatch(d -> d.code().equals("UY050")),
                "no_cycle_outside 默认拒绝所有循环", out);

        if (failures > 0) {
            System.exit(1);
        }
    }
    private static java.util.List<com.uniyaml.core.recipe.RecipeFilter> filtersFrom(
            java.util.List<com.uniyaml.core.Instruction> instructions) {
        java.util.List<com.uniyaml.core.recipe.RecipeFilter> filters = new java.util.ArrayList<>();
        for (com.uniyaml.core.Instruction instruction : instructions) {
            if ("recipe_remove".equals(instruction.directive())
                    && instruction.value() instanceof java.util.List<?> list) {
                for (Object item : list) {
                    if (item instanceof com.uniyaml.core.recipe.RecipeFilter filter) {
                        filters.add(filter);
                    }
                }
            }
        }
        return filters;
    }

    private static com.uniyaml.core.topology.TopologyConfig topologyFrom(
            java.util.List<com.uniyaml.core.Instruction> instructions) {
        for (com.uniyaml.core.Instruction instruction : instructions) {
            if ("topology".equals(instruction.directive())
                    && instruction.value() instanceof com.uniyaml.core.topology.TopologyConfig config) {
                return config;
            }
        }
        return com.uniyaml.core.topology.TopologyConfig.empty();
    }

    private static void runTemplatesCheck(PrintStream out) {
        int failures = 0;
        out.println("\n== 模板自检 ==");

        String text = "_templates:\n"
                + "  base_smelt:\n"
                + "    type: minecraft:smelting\n"
                + "    cookingtime: 100\n"
                + "    experience: 0.1\n"
                + "recipes:\n"
                + "  uniyaml:fast_iron:\n"
                + "    template: base_smelt\n"
                + "    ingredient: minecraft:iron_ore\n"
                + "    result: minecraft:iron_ingot\n"
                + "    cookingtime: 50\n";
        var source = new com.uniyaml.core.SourceFile(java.nio.file.Path.of("t.yaml"), text);
        var store = new com.uniyaml.core.template.TemplateStore();
        var diagnostics = new java.util.ArrayList<com.uniyaml.core.Diagnostic>();
        var read = com.uniyaml.core.YamlReader.read(source);
        store.collect(read.root(), diagnostics);

        var compiled = new com.uniyaml.core.ScriptCompiler(
                com.uniyaml.core.DirectiveRegistry.builtin())
                .withTemplates(store).compile(source);

        var emitted = new java.util.LinkedHashMap<String, String>();
        for (var instruction : compiled.instructions()) {
            if ("recipes".equals(instruction.directive())
                    && instruction.value() instanceof java.util.Map<?, ?> map) {
                map.forEach((key, value) -> emitted.put(String.valueOf(key), String.valueOf(value)));
            }
        }
        failures += check(emitted.size() == 1, "模板展开后产出一条配方", out);
        String json = emitted.values().stream().findFirst().orElse("");
        Object parsed = com.uniyaml.core.contract.ContractValidator.read(json);
        boolean merged = parsed instanceof java.util.Map<?, ?> recipe
                && recipe.get("cookingtime") instanceof Number cooking
                && cooking.intValue() == 50
                && recipe.get("experience") instanceof Number exp
                && Math.abs(exp.doubleValue() - 0.1) < 1e-9;
        failures += check(merged, "自身字段覆盖模板字段，未覆盖的保留", out);

        String missing = "_templates: {}\nrecipes:\n  uniyaml:x:\n    template: nope\n";
        var missingSource = new com.uniyaml.core.SourceFile(java.nio.file.Path.of("m.yaml"), missing);
        var missingCompiled = new com.uniyaml.core.ScriptCompiler(
                com.uniyaml.core.DirectiveRegistry.builtin())
                .withTemplates(new com.uniyaml.core.template.TemplateStore())
                .compile(missingSource);
        failures += check(missingCompiled.diagnostics().stream()
                        .anyMatch(d -> d.code().equals("UY044")),
                "引用不存在的模板报 UY044", out);

        String cycle = "_templates:\n"
                + "  a:\n    template: b\n    x: 1\n"
                + "  b:\n    template: a\n    y: 2\n"
                + "recipes:\n  uniyaml:z:\n    template: a\n    ingredient: minecraft:stone\n"
                + "    result: minecraft:stone\n    type: minecraft:smelting\n";
        var cycleSource = new com.uniyaml.core.SourceFile(java.nio.file.Path.of("c.yaml"), cycle);
        var cycleStore = new com.uniyaml.core.template.TemplateStore();
        var cycleDiagnostics = new java.util.ArrayList<com.uniyaml.core.Diagnostic>();
        var cycleRead = com.uniyaml.core.YamlReader.read(cycleSource);
        cycleStore.collect(cycleRead.root(), cycleDiagnostics);
        var cycleCompiled = new com.uniyaml.core.ScriptCompiler(
                com.uniyaml.core.DirectiveRegistry.builtin())
                .withTemplates(cycleStore).compile(cycleSource);
        failures += check(cycleCompiled.diagnostics().stream()
                        .anyMatch(d -> d.code().equals("UY045")),
                "模板循环引用报 UY045", out);

        if (failures > 0) {
            System.exit(1);
        }
    }
    private static void runTopologyCheck(PrintStream out) {
        var span = new com.uniyaml.core.SourceSpan(java.nio.file.Path.of("topo.yaml"), 1, 1, 1, 1);
        var baseline = java.util.List.of(
                new com.uniyaml.core.recipe.RecipeGraph.Entry("r1", "t", java.util.List.of("A"), java.util.List.of("B")),
                new com.uniyaml.core.recipe.RecipeGraph.Entry("r2", "t", java.util.List.of("B"), java.util.List.of("A")),
                new com.uniyaml.core.recipe.RecipeGraph.Entry("r3", "t", java.util.List.of("C"), java.util.List.of("D")));

        int failures = 0;
        out.println("\n== 拓扑工作流自检 ==");

        var filter = new com.uniyaml.core.recipe.RecipeFilter("r3", null, null, null, null, span);
        var diagnostics = com.uniyaml.core.topology.TopologyAnalyzer.analyze(
                baseline, java.util.List.of(), java.util.List.of(filter), span,
                com.uniyaml.core.topology.TopologyConfig.empty());
        failures += check(diagnostics.stream().anyMatch(d -> d.code().equals("UY042")),
                "删配方时提示失去唯一来源", out);
        failures += check(diagnostics.stream().anyMatch(d -> d.message().contains("minecraft") == false
                        || d.message().contains("D")),
                "诊断里带上具体物品", out);

        var allowFilter = new com.uniyaml.core.recipe.RecipeFilter("r3", null, null, null, null, true, span);
        var allowed = com.uniyaml.core.topology.TopologyAnalyzer.analyze(
                baseline, java.util.List.of(), java.util.List.of(allowFilter), span,
                com.uniyaml.core.topology.TopologyConfig.empty());
        failures += check(allowed.stream().noneMatch(d -> d.code().equals("UY042")),
                "allow_orphans 可关闭提示", out);

        var orphanAllowed = com.uniyaml.core.topology.TopologyAnalyzer.analyze(
                baseline, java.util.List.of(), java.util.List.of(filter), span,
                new com.uniyaml.core.topology.TopologyConfig(java.util.List.of(),
                        java.util.Set.of("D"), false));
        failures += check(orphanAllowed.stream().noneMatch(d -> d.code().equals("UY042")),
                "topology.allowed_orphans 可关闭提示", out);

        var added = java.util.List.of(new com.uniyaml.core.recipe.RecipeGraph.Entry(
                "r9", "t", java.util.List.of("D"), java.util.List.of("C")));
        var cycleDiagnostics = com.uniyaml.core.topology.TopologyAnalyzer.analyze(
                baseline, added, java.util.List.of(), span,
                com.uniyaml.core.topology.TopologyConfig.empty());
        failures += check(cycleDiagnostics.stream().anyMatch(d -> d.code().equals("UY043")),
                "新增配方形成循环时提示", out);

        var cycleAllowed = com.uniyaml.core.topology.TopologyAnalyzer.analyze(
                baseline, added, java.util.List.of(), span,
                new com.uniyaml.core.topology.TopologyConfig(
                        java.util.List.of(java.util.List.of("C", "D")), java.util.Set.of(), false));
        failures += check(cycleAllowed.stream().noneMatch(d -> d.code().equals("UY043")),
                "allowed_cycles 可标记为设计意图", out);

        if (failures > 0) {
            System.exit(1);
        }
    }
    private static void runAnalyze(Path file, Path removalsDir, PrintStream out) {
        java.util.List<com.uniyaml.core.recipe.RecipeGraph.Entry> entries = new java.util.ArrayList<>();
        try {
            Object root = com.uniyaml.core.contract.ContractValidator.read(
                    java.nio.file.Files.readString(file, java.nio.charset.StandardCharsets.UTF_8));
            if (root instanceof java.util.Map<?, ?> map && map.get("recipes") instanceof java.util.List<?> list) {
                for (Object item : list) {
                    if (item instanceof java.util.Map<?, ?> recipe) {
                        entries.add(new com.uniyaml.core.recipe.RecipeGraph.Entry(
                                String.valueOf(recipe.get("id")),
                                String.valueOf(recipe.get("type")),
                                strings(recipe.get("inputs")),
                                strings(recipe.get("outputs")),
                                Boolean.TRUE.equals(recipe.get("tagged"))));
                    }
                }
            }
        } catch (Exception e) {
            out.println("读取配方快照失败: " + e.getMessage());
            System.exit(1);
            return;
        }

        var graph = com.uniyaml.core.recipe.RecipeGraph.of(entries);
        out.printf("%n== 配方拓扑（%d 条配方）==%n", graph.recipeCount());
        out.printf("  产物 %d 种，被消耗 %d 种%n", graph.producedItems().size(),
                graph.consumedItems().size());

        var cycles = graph.cycles();
        out.printf("  循环依赖 %d 组%n", cycles.size());
        cycles.stream().limit(3).forEach(cycle -> out.println("    " + String.join(" ⇄ ", cycle)));

        out.printf("  无消耗的产物 %d 种%n", graph.orphanOutputCount());
        graph.orphanOutputs(8).forEach(item -> out.println("    " + item));

        var single = graph.singleSourceItems();
        out.printf("  唯一来源物品 %d 种%n", single.size());
        single.stream().limit(8).forEach(item -> out.println("    " + item));

        if (removalsDir != null) {
            var filters = collectRemovalFilters(removalsDir);
            var impact = graph.removalImpact(filters);
            long breaking = impact.values().stream().filter(list -> !list.isEmpty()).count();
            out.printf("  删除影响：命中 %d 条配方，其中 %d 条会让物品失去唯一来源%n",
                    impact.size(), breaking);
            impact.forEach((recipe, items) -> {
                if (!items.isEmpty()) {
                    out.println("    " + recipe + " → " + String.join(", ", items));
                }
            });
        }
    }

    private static java.util.List<String> strings(Object value) {
        java.util.List<String> result = new java.util.ArrayList<>();
        if (value instanceof java.util.List<?> list) {
            for (Object item : list) {
                if (item instanceof String text) {
                    result.add(text);
                }
            }
        }
        return result;
    }

    private static java.util.List<com.uniyaml.core.recipe.RecipeFilter> collectRemovalFilters(Path dir) {
        java.util.List<com.uniyaml.core.recipe.RecipeFilter> filters = new java.util.ArrayList<>();
        try (var stream = java.nio.file.Files.walk(dir)) {
            for (Path path : stream.filter(p -> p.toString().endsWith(".yaml")).sorted().toList()) {
                var compiled = new com.uniyaml.core.ScriptCompiler(
                        com.uniyaml.core.DirectiveRegistry.builtin())
                        .compile(com.uniyaml.core.SourceFile.read(path));
                for (var instruction : compiled.instructions()) {
                    if ("recipe_remove".equals(instruction.directive())
                            && instruction.value() instanceof java.util.List<?> list) {
                        for (Object item : list) {
                            if (item instanceof com.uniyaml.core.recipe.RecipeFilter filter) {
                                filters.add(filter);
                            }
                        }
                    }
                }
            }
        } catch (Exception e) {
            System.err.println("读取删除规则失败: " + e.getMessage());
        }
        return filters;
    }

    private static void runAnalyzeCheck(PrintStream out) {
        var entries = java.util.List.of(
                new com.uniyaml.core.recipe.RecipeGraph.Entry("r1", "t", java.util.List.of("A"), java.util.List.of("B")),
                new com.uniyaml.core.recipe.RecipeGraph.Entry("r2", "t", java.util.List.of("B"), java.util.List.of("A")),
                new com.uniyaml.core.recipe.RecipeGraph.Entry("r3", "t", java.util.List.of("C"), java.util.List.of("D")),
                new com.uniyaml.core.recipe.RecipeGraph.Entry("r4", "t", java.util.List.of("E"), java.util.List.of("F")));
        var graph = com.uniyaml.core.recipe.RecipeGraph.of(entries);

        int failures = 0;
        out.println("\n== 配方拓扑自检 ==");
        failures += check(!graph.cycles().isEmpty(), "能发现循环依赖", out);
        failures += check(graph.orphanOutputs(10).contains("D"), "能发现孤儿产物", out);
        failures += check(graph.singleSourceItems().contains("F"), "能找出唯一来源物品", out);
        failures += check(graph.itemsLosingLastSource("r4").contains("F"), "删除影响定位到物品", out);

        var span = new com.uniyaml.core.SourceSpan(java.nio.file.Path.of("t.yaml"), 1, 1, 1, 1);
        var filter = new com.uniyaml.core.recipe.RecipeFilter("r3", null, null, null, null, span);
        var impact = graph.removalImpact(java.util.List.of(filter));
        failures += check(impact.containsKey("r3") && impact.get("r3").contains("D"),
                "按 id 预演删除影响", out);

        if (failures > 0) {
            System.exit(1);
        }
    }
    private static void runRefsCheck(PrintStream out) {
        var span = new com.uniyaml.core.SourceSpan(java.nio.file.Path.of("refs.yaml"), 1, 1, 1, 1);
        com.uniyaml.core.registry.RegistrySnapshot.INSTANCE.restore(
                java.util.Set.of("minecraft:stone", "minecraft:iron_ingot", "uniyaml:ruby"),
                java.util.Set.of("minecraft:stone"),
                java.util.Set.of("c:ingots"),
                java.util.Set.of("minecraft:mineable/pickaxe"));

        int failures = 0;
        out.println("\n== 引用完整性 ==");

        var known = new java.util.ArrayList<com.uniyaml.core.Diagnostic>();
        com.uniyaml.core.recipe.ReferenceChecker.check(
                java.util.Map.of("item", "minecraft:stone"), span, known);
        failures += check(known.isEmpty(), "已知物品不报错", out);

        var unknownItem = new java.util.ArrayList<com.uniyaml.core.Diagnostic>();
        com.uniyaml.core.recipe.ReferenceChecker.check(
                java.util.Map.of("item", "minecraft:not_a_thing"), span, unknownItem);
        failures += check(unknownItem.size() == 1
                && unknownItem.get(0).code().equals("UY040"), "未知物品报 UY040", out);

        var knownTag = new java.util.ArrayList<com.uniyaml.core.Diagnostic>();
        com.uniyaml.core.recipe.ReferenceChecker.check(
                java.util.Map.of("tag", "c:ingots"), span, knownTag);
        failures += check(knownTag.isEmpty(), "已知标签不报错", out);

        var unknownTag = new java.util.ArrayList<com.uniyaml.core.Diagnostic>();
        com.uniyaml.core.recipe.ReferenceChecker.check(
                java.util.Map.of("tag", "c:not_a_tag"), span, unknownTag);
        failures += check(unknownTag.size() == 1
                && unknownTag.get(0).code().equals("UY041"), "未知标签报 UY041", out);

        var nested = new java.util.ArrayList<com.uniyaml.core.Diagnostic>();
        com.uniyaml.core.recipe.ReferenceChecker.check(
                java.util.Map.of("ingredients", java.util.List.of(
                        java.util.Map.of("item", "minecraft:stone"),
                        java.util.Map.of("item", "minecraft:bogus"))),
                span, nested);
        failures += check(nested.size() == 1, "嵌套 ingredients 也能检查", out);

        com.uniyaml.core.registry.RegistrySnapshot.INSTANCE.clear();

        if (failures > 0) {
            System.exit(1);
        }
    }
    private static void runVarsCheck(PrintStream out) {
        var variables = new com.uniyaml.core.vars.Variables();
        int failures = 0;

        out.println("\n== 持久变量 ==");
        failures += check(variables.get("heals") == 0.0, "未赋值变量按 0", out);

        variables.set("heals", 2);
        failures += check(variables.get("heals") == 2.0, "set 生效", out);

        variables.add("heals", 1);
        failures += check(variables.get("heals") == 3.0, "add 生效", out);

        var reloaded = com.uniyaml.core.vars.Variables.fromJson(variables.toJson());
        failures += check(reloaded.get("heals") == 3.0, "JSON 往返保持数值", out);

        var expr = com.uniyaml.core.event.ExprParser.parse("vars.heals < 3");
        var values = variables.asEvaluationValues();
        boolean below = com.uniyaml.core.event.Evaluator.truthy(
                com.uniyaml.core.event.Evaluator.eval(expr, values::get));
        failures += check(!below, "vars.heals < 3 在 heals=3 时为假", out);

        variables.set("heals", 1);
        boolean stillBelow = com.uniyaml.core.event.Evaluator.truthy(
                com.uniyaml.core.event.Evaluator.eval(expr, variables.asEvaluationValues()::get));
        failures += check(stillBelow, "vars.heals < 3 在 heals=1 时为真", out);

        var missing = com.uniyaml.core.event.ExprParser.parse("vars.never_set < 3");
        boolean missingTrue = com.uniyaml.core.event.Evaluator.truthy(
                com.uniyaml.core.event.Evaluator.eval(missing, variables.asEvaluationValues()::get));
        failures += check(missingTrue, "未赋值变量参与比较按 0", out);

        failures += check(variables.toJson().lines().count() == 3, "规范 JSON 按键输出", out);

        String rendered = com.uniyaml.core.event.Templates.render(
                "第 ${vars.heals} 次", variables.asEvaluationValues()::get);
        failures += check(rendered.equals("第 1 次"), "模板可替换变量", out);

        String mixed = com.uniyaml.core.event.Templates.render(
                "${player.name} 有 ${vars.heals}",
                path -> "player.name".equals(path) ? "Steve" : variables.asEvaluationValues().get(path));
        failures += check(mixed.equals("Steve 有 1"), "模板可混用事件属性与变量", out);

        failures += check(com.uniyaml.core.event.Templates.paths("a ${x} b ${y.z}")
                        .equals(java.util.List.of("x", "y.z")),
                "能提取模板路径", out);

        // Regression: ${...} inside events are runtime templates, not undefined file variables (UY113).
        String runtimeTemplates = """
                on:
                  - event: player.logged_in
                    do:
                      - message: "&a欢迎 ${player.name}，第 ${vars.boots} 次"
                      - log: "签到 ${pvar.checkin}"
                      - add_var: {name: boots, delta: 1}
                """;
        var compiledTemplates = new com.uniyaml.core.ScriptCompiler(
                com.uniyaml.core.DirectiveRegistry.builtin())
                .compile(new com.uniyaml.core.SourceFile(
                        java.nio.file.Path.of("runtime-template.yaml"), runtimeTemplates));
        failures += check(compiledTemplates.diagnostics().stream()
                        .noneMatch(diagnostic -> diagnostic.code().equals("UY113")),
                "运行时模板不报 UY113（事件属性 / vars / pvar）", out);
        failures += check(compiledTemplates.instructions().stream()
                        .anyMatch(instruction -> "on".equals(instruction.directive())),
                "on: 子树照常产出事件绑定", out);
        failures += check(compiledTemplates.instructions().stream()
                        .anyMatch(instruction -> String.valueOf(instruction.value())
                                .contains("${vars.boots}")),
                "运行时模板原样保留（交给游戏渲染）", out);

        var compiledTypo = new com.uniyaml.core.ScriptCompiler(
                com.uniyaml.core.DirectiveRegistry.builtin())
                .compile(new com.uniyaml.core.SourceFile(
                        java.nio.file.Path.of("typo.yaml"), "log: \"第 ${bogus} 次\"\n"));
        failures += check(compiledTypo.diagnostics().stream()
                        .anyMatch(diagnostic -> diagnostic.code().equals("UY113")),
                "拼错的文件变量仍报 UY113", out);

        var playerVariables = new com.uniyaml.core.vars.PlayerVariables();
        String uuid = "0f8b7c1e-0000-0000-0000-000000000001";
        failures += check(playerVariables.get(uuid, "checkin") == 0.0, "玩家变量未赋值按 0", out);
        playerVariables.set(uuid, "checkin", 2);
        playerVariables.add(uuid, "checkin", 1);
        failures += check(playerVariables.get(uuid, "checkin") == 3.0, "玩家变量 set/add 生效", out);

        var restoredPlayers = com.uniyaml.core.vars.PlayerVariables.fromJson(playerVariables.toJson());
        failures += check(restoredPlayers.get(uuid, "checkin") == 3.0, "玩家变量 JSON 往返", out);

        var playerExpr = com.uniyaml.core.event.ExprParser.parse("pvar.checkin < 3");
        boolean playerFalse = com.uniyaml.core.event.Evaluator.truthy(
                com.uniyaml.core.event.Evaluator.eval(playerExpr,
                        playerVariables.asEvaluationValues(uuid)::get));
        failures += check(!playerFalse, "pvar 条件在 checkin=3 时为假", out);

        if (failures > 0) {
            System.exit(1);
        }
    }

    private static void runFilterCheck(List<com.uniyaml.core.Instruction> instructions, PrintStream out) {
        java.util.List<com.uniyaml.core.recipe.RecipeFilter> filters = new java.util.ArrayList<>();
        for (com.uniyaml.core.Instruction instruction : instructions) {
            if ("recipe_remove".equals(instruction.directive())
                    && instruction.value() instanceof java.util.List<?> list) {
                for (Object item : list) {
                    if (item instanceof com.uniyaml.core.recipe.RecipeFilter filter) {
                        filters.add(filter);
                    }
                }
            }
        }

        out.printf("%n== 配方过滤（%d 条条件）==%n", filters.size());
        for (com.uniyaml.core.recipe.RecipeFilter filter : filters) {
            out.println("  " + filter.describe() + "  @" + filter.span().shortLocation());
        }

        record Sample(String id, String type, java.util.List<String> outputs,
                      java.util.List<String> inputs) implements com.uniyaml.core.recipe.RecipeView {
        }

        java.util.List<com.uniyaml.core.recipe.RecipeView> samples = java.util.List.of(
                new Sample("minecraft:torch", "minecraft:crafting_shaped",
                        java.util.List.of("minecraft:torch"),
                        java.util.List.of("minecraft:stick", "minecraft:coal")),
                new Sample("minecraft:chest", "minecraft:crafting_shaped",
                        java.util.List.of("minecraft:chest"),
                        java.util.List.of("minecraft:oak_planks")),
                new Sample("create:crushing/iron_ore", "create:crushing",
                        java.util.List.of("create:crushed_raw_iron"),
                        java.util.List.of("minecraft:iron_ore")),
                new Sample("minecraft:iron_ingot_from_smelting", "minecraft:smelting",
                        java.util.List.of("minecraft:iron_ingot"),
                        java.util.List.of("minecraft:iron_ore")));

        int failures = 0;
        for (com.uniyaml.core.recipe.RecipeView sample : samples) {
            boolean removed = filters.stream().anyMatch(filter -> filter.matches(sample));
            out.println("  " + (removed ? "移除" : "保留") + "  " + sample.id());
        }

        Sample torch = (Sample) samples.get(0);
        Sample chest = (Sample) samples.get(1);
        Sample create = (Sample) samples.get(2);
        Sample smelt = (Sample) samples.get(3);

        failures += check(filters.size() == 4, "解析出 4 条过滤条件", out);
        failures += check(filters.stream().anyMatch(filter -> filter.matches(torch)),
                "按 id 移除火把", out);
        failures += check(filters.stream().anyMatch(filter -> filter.matches(chest)),
                "按 output + type 移除箱子", out);
        failures += check(filters.stream().anyMatch(filter -> filter.matches(create)),
                "按 mod 移除 create 配方", out);
        failures += check(filters.stream().noneMatch(filter -> filter.matches(smelt)),
                "不相关配方保持不变", out);

        if (failures > 0) {
            System.exit(1);
        }
    }

    private static void runContentCheck(List<String> targets, PrintStream out) {        int errors = 0;
        for (String target : targets) {
            com.uniyaml.core.content.ContentBootstrap.Content content =
                    com.uniyaml.core.content.ContentBootstrap.load(Path.of(target));

            out.printf("%n启动期内容（%s）: 物品 %d、方块 %d、诊断 %d%n", target,
                    content.items().size(), content.blocks().size(), content.diagnostics().size());

            for (com.uniyaml.core.content.ItemDef def : content.items().values()) {
                String note = def.id().startsWith("uniyaml:")
                        ? "注册为 " + def.id()
                        : "跳过（非 uniyaml 命名空间）";
                out.println("  物品  " + def.id() + "  →  " + note + "  [" + def.summary() + "]");
            }
            for (com.uniyaml.core.content.BlockDef def : content.blocks().values()) {
                String note = def.id().startsWith("uniyaml:")
                        ? "注册为 " + def.id() + "（含方块物品）"
                        : "跳过（非 uniyaml 命名空间）";
                out.println("  方块  " + def.id() + "  →  " + note + "  [" + def.summary() + "]");
            }
            for (com.uniyaml.core.Diagnostic diagnostic : content.diagnostics()) {
                if (diagnostic.isError()) {
                    out.println("  [" + diagnostic.code() + "] " + diagnostic.message());
                    errors++;
                } else {
                    out.println("  [警告 " + diagnostic.code() + "] " + diagnostic.message());
                }
            }
        }
        if (errors > 0) {
            System.exit(1);
        }
    }

    /**
     * Write generated content to disk.
     *
     * <p>Defence in depth: paths are validated during compilation ({@code ResourceId} / {@code UY025});
     * here every key must resolve inside the output directory, or the whole write fails,
     * so a single missing check upstream cannot write outside the project.</p>
     */
    private static int writeFiles(Path dir, java.util.Map<String, String> files) throws IOException {
        Path root = dir.toAbsolutePath().normalize();
        int written = 0;
        for (java.util.Map.Entry<String, String> entry : files.entrySet()) {
            Path target = dir.resolve(entry.getKey()).normalize();
            if (!target.toAbsolutePath().startsWith(root)) {
                throw new IOException("拒绝写出目录外的路径: " + entry.getKey());
            }
            Files.createDirectories(target.getParent());
            Files.writeString(target, entry.getValue(), StandardCharsets.UTF_8);
            written++;
        }
        return written;
    }

    private static void runCacheCheck(DirectiveRegistry registry, List<Path> files, PrintStream out)
            throws IOException {
        Path work = Path.of("x-lint", "cache-check");
        if (Files.exists(work)) {
            try (Stream<Path> walk = Files.walk(work)) {
                walk.sorted(Comparator.reverseOrder()).forEach(path -> path.toFile().delete());
            }
        }
        Files.createDirectories(work);

        List<Path> copies = new ArrayList<>();
        for (Path file : files) {
            Path copy = work.resolve(file.getFileName().toString());
            Files.copy(file, copy, StandardCopyOption.REPLACE_EXISTING);
            copies.add(copy);
        }

        ScriptCache cache = new ScriptCache(registry);

        out.println("== 增量编译自检 ==");
        pass(cache, copies, "第 1 轮 冷启动", out);

        pass(cache, copies, "第 2 轮 无改动", out);

        Files.setLastModifiedTime(copies.get(0), FileTime.fromMillis(System.currentTimeMillis() + 5_000));
        pass(cache, copies, "第 3 轮 只改 mtime（模拟保存但内容没变）", out);

        Path edited = copies.get(copies.size() - 1);
        Files.writeString(edited, Files.readString(edited) + "\n# edited by cache check\n",
                StandardCharsets.UTF_8);
        pass(cache, copies, "第 4 轮 真改一个文件的内容", out);
    }

    private static void pass(ScriptCache cache, List<Path> files, String label, PrintStream out) {
        cache.resetStats();
        long started = System.nanoTime();
        long parseNanos = 0;
        int diagnostics = 0;

        for (Path file : files) {
            long fileStart = System.nanoTime();
            try {
                CompiledScript compiled = cache.compile(file);
                diagnostics += compiled.diagnostics().size();
            } catch (IOException e) {
                out.println("  读取失败 " + file + ": " + e.getMessage());
            }
            parseNanos += System.nanoTime() - fileStart;
        }

        long totalMillis = (System.nanoTime() - started) / 1_000_000;
        out.printf("%-42s 命中 %d · 重编译 %d · 总耗时 %dms · 诊断 %d%n",
                label, cache.hits(), cache.misses(), totalMillis, diagnostics);
        out.printf("%-42s %d 个文件，平均 %.2f ms/文件%n", "", files.size(),
                files.isEmpty() ? 0.0 : parseNanos / 1_000_000.0 / files.size());
    }

    private static Path autoConfigDir(List<String> targets) {
        if (targets.isEmpty()) {
            Path def = Path.of("config", "uniyaml");
            return Files.isDirectory(def) ? def.toAbsolutePath().normalize() : null;
        }
        for (String target : targets) {
            Path path = Path.of(target).toAbsolutePath().normalize();
            Path current = Files.isDirectory(path) ? path : path.getParent();
            while (current != null) {
                Path parent = current.getParent();
                if ("uniyaml".equals(fileName(current)) && parent != null
                        && "config".equals(fileName(parent))) {
                    return current;
                }
                current = parent;
            }
        }
        return null;
    }

    private static String fileName(Path path) {
        return path.getFileName() == null ? "" : path.getFileName().toString();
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
