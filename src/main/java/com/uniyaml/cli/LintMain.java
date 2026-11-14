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

import com.uniyaml.core.CompiledScript;
import com.uniyaml.core.DirectiveRegistry;
import com.uniyaml.core.SchemaGenerator;
import com.uniyaml.core.ScriptCache;
import com.uniyaml.core.ScriptCompiler;
import com.uniyaml.core.SourceFile;

/**
 * 离线 lint：不启动游戏，直接校验脚本目录。
 *
 * <pre>
 * java -cp uniyaml-core.jar:snakeyaml.jar com.uniyaml.cli.LintMain [选项] [路径...]
 *
 *   --schema   打印 JSON Schema
 *   --cache    增量编译自检：冷/热/只改 mtime/真改内容 四轮对比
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
        boolean probeCheck = false;
        boolean contractsCheck = false;
        boolean conformanceCheck = false;
        boolean conformanceWrite = false;
        Path emitDir = null;
        Path packDir = null;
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
                case "--contracts-dir" -> {
                    if (i + 1 >= args.length) {
                        System.err.println("--contracts-dir 需要一个目录");
                        return;
                    }
                    contractsDir = Path.of(args[++i]);
                }
                case "--probe" -> probeCheck = true;
                case "--contracts" -> contractsCheck = true;
                case "--conformance" -> conformanceCheck = true;
                case "--conformance-write" -> conformanceWrite = true;
                case "--normalize" -> {
                    if (i + 1 >= args.length) {
                        System.err.println("--normalize 需要一个输入文件");
                        return;
                    }
                    normalizeIn = Path.of(args[++i]);
                }
                case "--out" -> {
                    if (i + 1 >= args.length) {
                        System.err.println("--out 需要一个输出文件");
                        return;
                    }
                    normalizeOut = Path.of(args[++i]);
                }
                case "--emit" -> {
                    if (i + 1 >= args.length) {
                        System.err.println("--emit 需要一个输出目录参数");
                        return;
                    }
                    emitDir = Path.of(args[++i]);
                }
                case "--pack" -> {
                    if (i + 1 >= args.length) {
                        System.err.println("--pack 需要一个输出目录参数");
                        return;
                    }
                    packDir = Path.of(args[++i]);
                }
                default -> {
                    if (!arg.isBlank()) {
                        targets.add(arg);
                    }
                }
            }
        }

        DirectiveRegistry registry = DirectiveRegistry.builtin();

        if (schemaOnly) {
            out.println(SchemaGenerator.toJson(registry));
            return;
        }

        // 不依赖脚本文件的自检
        if (probeCheck) {
            runProbeCheck(out);
            return;
        }

        if (contractsCheck) {
            Path dir = targets.isEmpty() ? Path.of("examples", "contracts") : Path.of(targets.get(0));
            runContractsCheck(dir, out);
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

        if (contractsDir != null) {
            com.uniyaml.core.contract.ContractLibrary.INSTANCE.load(contractsDir);
            out.printf("已加载契约库：%d 个类型（%d 个文件，跳过 %d）%n",
                    com.uniyaml.core.contract.ContractLibrary.INSTANCE.typeCount(),
                    com.uniyaml.core.contract.ContractLibrary.INSTANCE.fileCount(),
                    com.uniyaml.core.contract.ContractLibrary.INSTANCE.skippedFiles());
        }

        if (targets.isEmpty()) {
            boolean checkMode = cacheCheck || eventsCheck || filtersCheck || varsCheck || contentCheck
                    || manifestCheck;
            targets.add(checkMode
                    ? Path.of("examples", "scripts").toString()
                    : Path.of("config", "uniyaml", "scripts").toString());
        }

        List<Path> files = collect(targets);
        if (files.isEmpty()) {
            out.println("没有找到任何 .yaml / .yml 脚本（查找路径: " + String.join(", ", targets) + "）");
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

        ScriptCompiler compiler = new ScriptCompiler(registry);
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
                out.println("error[UY009]: 无法读取 " + file + ": " + e.getMessage());
                errors++;
                failedFiles++;
                continue;
            }

            if ((emitDir != null || packDir != null || packCheck || filtersCheck || manifestCheck)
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

        out.printf("%n共 %d 个文件，%d 个通过，%d 个有错误；错误 %d 条，警告 %d 条，用时 %d ms%n",
                files.size(), files.size() - failedFiles, failedFiles, errors, warnings, elapsedMillis);

        int packFailures = 0;
        if (emitDir != null || packDir != null || packCheck || manifestCheck) {
            java.util.Map<String, String> generated =
                    com.uniyaml.core.DatapackEmitter.emit(collected, emitDiagnostics);
            for (com.uniyaml.core.Diagnostic diagnostic : emitDiagnostics) {
                out.println("warning[" + diagnostic.code() + "]: " + diagnostic.message());
            }

            if (manifestCheck) {
                out.println(com.uniyaml.core.ContentManifest.of(generated, ""));
                out.printf("清单包含 %d 个文件%n", generated.size());
            }

            if (emitDir != null) {
                out.printf("已写出 %d 个数据包文件到 %s%n",
                        writeFiles(emitDir, generated), emitDir.toAbsolutePath());
            }

            if (packDir != null) {
                java.util.Map<String, String> complete = new java.util.LinkedHashMap<>(generated);
                complete.put("pack.mcmeta", com.uniyaml.core.pack.PackMeta.json("UniYAML scripts"));
                out.printf("已写出资源包（含 pack.mcmeta）%d 个文件到 %s%n",
                        writeFiles(packDir, complete), packDir.toAbsolutePath());
            }

            if (packCheck) {
                packFailures = runPackCheck(generated, out);
            }
        }

        if (varsCheck) {
            runVarsCheck(out);
        }

        if (filtersCheck) {
            runFilterCheck(collected, out);
        }

        if (eventsCheck) {
            runEventCheck(bindings, out);
        }

        if (errors > 0 || packFailures > 0) {
            System.exit(1);
        }
    }

    /** 事件绑定 dry-run：用事件定义里的样例值把条件跑一遍。 */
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

    /** 离线校验包索引：命名空间、列表、单资源查询、根文件。 */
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

        // 热重载依赖"内容哈希没变就不重复重载"，这里验证哈希的稳定性与敏感度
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

    private static int check(boolean condition, String description, PrintStream out) {
        out.println((condition ? "  [OK]   " : "  [FAIL] ") + description);
        return condition ? 0 : 1;
    }

    /**
     * 契约探测自检：用"模拟 oracle"（按原版 codec 的规则判定）跑一遍探测算法，
     * 再与手写基线对比。只要算法正确，探测结果应当与真实定义完全一致。
     */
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

    /** YAML/JSON 输入 → 校验 → 规范 JSON 输出（L3 编辑等级的最小闭环）。 */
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

    /** 一致性用例：每个目录含 environment.json + input/*.json + expected.json。 */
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

    /** 契约治理自检：版本绑定、信任分级、冲突解决、过期排除。 */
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

        // 结构校验：非法文件必须被逐条指出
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

        // YAML 作者输入 → 规范 JSON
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

    /** 模拟 Minecraft 的 codec 判定：按原版配方定义检查未知字段、必填与类型。 */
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

    /** 打印启动期会注册的内容，验证"注册"这条路径（不启动游戏）。 */
    /** 持久变量自检：默认值、增减、JSON 往返、表达式求值。 */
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

        // 玩家级变量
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

    /** 配方过滤自检：把解析出的条件跑在一组合成配方上，验证语义。 */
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
                    // 警告也要显示：UY030 就是"没写 texture，请把 PNG 放这里"的提示
                    out.println("  [警告 " + diagnostic.code() + "] " + diagnostic.message());
                }
            }
        }
        if (errors > 0) {
            System.exit(1);
        }
    }

    private static int writeFiles(Path dir, java.util.Map<String, String> files) throws IOException {
        int written = 0;
        for (java.util.Map.Entry<String, String> entry : files.entrySet()) {
            Path target = dir.resolve(entry.getKey());
            Files.createDirectories(target.getParent());
            Files.writeString(target, entry.getValue(), StandardCharsets.UTF_8);
            written++;
        }
        return written;
    }

    /**
     * 增量编译自检：把示例复制到临时目录，依次验证
     * 冷启动全量编译 → 无改动全命中 → 只改 mtime 仍命中 → 真改内容只重编译一个文件。
     */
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
