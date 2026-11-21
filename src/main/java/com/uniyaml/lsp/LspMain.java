package com.uniyaml.lsp;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.uniyaml.core.CompiledScript;
import com.uniyaml.core.Diagnostic;
import com.uniyaml.core.Directive;
import com.uniyaml.core.DirectiveRegistry;
import com.uniyaml.core.Instruction;
import com.uniyaml.core.JsonWriter;
import com.uniyaml.core.ScriptCompiler;
import com.uniyaml.core.SourceFile;
import com.uniyaml.core.SourceSpan;
import com.uniyaml.core.contract.ContractLibrary;
import com.uniyaml.core.contract.ContractValidator;
import com.uniyaml.core.recipe.RecipeFilter;
import com.uniyaml.core.topology.RecipeGraphEntries;
import com.uniyaml.core.topology.TopologyAnalyzer;
import com.uniyaml.core.topology.TopologyBaseline;
import com.uniyaml.core.topology.TopologyConfig;

/**
 * 最小 LSP 服务：让 VS Code 直接看到 UniYAML 的诊断、补全和拓扑影响。
 *
 * <p>用法：{@code java -cp <classes:snakeyaml> com.uniyaml.lsp.LspMain --root <工程目录>}。
 * 协议是标准 JSON-RPC over stdio（Content-Length 帧）。</p>
 */
public final class LspMain {

    private static Path recipesFile;
    private static Path ROOT;
    private static final Map<String, String> DOCUMENTS = com.uniyaml.lsp.LspDocuments.ALL;
    private static final java.util.Set<String> PUBLISHED_FILES = new java.util.LinkedHashSet<>();
    private static final DirectiveRegistry REGISTRY = DirectiveRegistry.builtin();

    /** 脚本目录里已声明的 id（启动时扫一次，保存时刷新）。 */
    private static volatile com.uniyaml.core.registry.DeclaredIds.Snapshot workspaceIds =
            new com.uniyaml.core.registry.DeclaredIds.Snapshot();
    private static long registryMtime = -1;
    private static long recipesMtime = -1;
    private static long contractsMtime = -1;

    private LspMain() {
    }

    public static void main(String[] args) throws Exception {
        Path root = null;
        Path contracts = null;
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--root" -> root = Path.of(args[++i]);
                case "--recipes" -> recipesFile = Path.of(args[++i]);
                case "--contracts" -> contracts = Path.of(args[++i]);
                default -> {
                }
            }
        }
        ROOT = root;
        if (root != null) {
            if (recipesFile == null) {
                recipesFile = root.resolve("config/uniyaml/recipes.json");
            }
            if (contracts == null) {
                contracts = root.resolve("config/uniyaml/contracts");
            }
        }
        if (contracts != null && Files.isDirectory(contracts)) {
            ContractLibrary.INSTANCE.load(contracts);
            contractsMtime = dirSignature(contracts);
        }
        if (recipesFile != null && Files.isRegularFile(recipesFile)) {
            TopologyBaseline.INSTANCE.load(recipesFile);
            recipesMtime = mtime(recipesFile);
        }
        refreshWorkspaceIds();
        loadSnapshotIfChanged();

        java.io.InputStream in = System.in;
        OutputStream out = System.out;
        while (true) {
            String body = readMessage(in);
            if (body == null) {
                return;
            }
            try {
                handle(body, out);
            } catch (Exception e) {
                // 单个消息失败不能让服务端退出
                System.err.println("uniyaml-lsp: " + e);
            }
        }
    }

    private static String readMessage(java.io.InputStream in) throws IOException {
        int length = -1;
        StringBuilder header = new StringBuilder();
        while (true) {
            int b = in.read();
            if (b < 0) {
                return null;
            }
            if (b == '\n') {
                String line = header.toString().replace("\r", "");
                header.setLength(0);
                if (line.isEmpty()) {
                    break;
                }
                if (line.toLowerCase().startsWith("content-length:")) {
                    length = Integer.parseInt(line.substring(line.indexOf(':') + 1).trim());
                }
            } else {
                header.append((char) b);
            }
        }
        if (length < 0) {
            return null;
        }
        byte[] buffer = in.readNBytes(length);
        if (buffer.length < length) {
            return null;
        }
        return new String(buffer, StandardCharsets.UTF_8);
    }

    private static void handle(String body, OutputStream out) throws IOException {
        if (!(ContractValidator.read(body) instanceof Map<?, ?> message)) {
            return;
        }
        String method = message.get("method") instanceof String text ? text : "";
        Object id = message.get("id");
        Object rawParams = message.get("params");
        Map<?, ?> params = rawParams instanceof Map<?, ?> map ? map : Map.of();

        switch (method) {
            case "initialize" -> respond(out, id, Map.of(
                    "capabilities", serverCapabilities(),
                    "serverInfo", Map.of("name", "uniyaml-lsp", "version", "0.1.0")));
            case "initialized" -> publishWorkspace(out);
            case "shutdown" -> respond(out, id, null);
            case "exit" -> System.exit(0);
            case "textDocument/didOpen", "textDocument/didChange" -> publish(out, params);
            case "textDocument/didSave" -> {
                refreshWorkspaceIds();
                publish(out, params);
                publishWorkspace(out);
            }
            // 服务端 /uniyaml probe all 会改写 contracts/；编辑器侧监听文件变化后
            // 重读快照并重新诊断，不用等下一次保存或重启编辑器。
            case "workspace/didChangeWatchedFiles" -> {
                refreshWorkspaceIds();
                loadSnapshotIfChanged();
                publishWorkspace(out);
            }
            case "textDocument/completion" -> complete(out, id, params);
            case "textDocument/semanticTokens/full" -> semanticTokens(out, id, params);
            case "uniyaml/recipeJson" -> recipeJson(out, id, params);
            case "uniyaml/recipeTemplate" -> recipeTemplate(out, id, params);
            case "textDocument/hover" -> hoverRequest(out, id, params);
            case "textDocument/definition" -> definitionRequest(out, id, params);
            case "textDocument/documentSymbol" -> respond(out, id,
                    com.uniyaml.lsp.LspNavigation.symbols(featureDoc(params)));
            case "uniyaml/expandedSymbols" -> respond(out, id,
                    com.uniyaml.lsp.LspNavigation.expandedSymbols(featureDoc(params)));
            case "uniyaml/itemIcons" -> respond(out, id,
                    com.uniyaml.lsp.LspNavigation.itemIcons(featureDoc(params), ROOT));
            case "uniyaml/modifyImpact" -> respond(out, id,
                    ImpactAnalyzer.analyzeModification(featureDoc(params),
                            params.get("originalText") instanceof String text ? text : null));
            case "textDocument/foldingRange" -> respond(out, id,
                    com.uniyaml.lsp.LspNavigation.foldingRanges(featureDoc(params)));
            case "textDocument/documentHighlight" -> {
                LspFeatures.Doc doc = featureDoc(params);
                int[] position = positionOf(params);
                respond(out, id, doc == null ? List.of()
                        : com.uniyaml.lsp.LspNavigation.highlights(doc, position[0], position[1]));
            }
            case "textDocument/prepareRename" -> {
                LspFeatures.Doc doc = featureDoc(params);
                int[] position = positionOf(params);
                respond(out, id, doc == null ? null
                        : com.uniyaml.lsp.LspNavigation.prepareRename(doc, position[0], position[1]));
            }
            case "textDocument/rename" -> {
                LspFeatures.Doc doc = featureDoc(params);
                int[] position = positionOf(params);
                String newName = params.get("newName") instanceof String value ? value : "";
                respond(out, id, doc == null ? null
                        : com.uniyaml.lsp.LspNavigation.rename(doc, position[0], position[1], newName));
            }
            case "textDocument/references" -> {
                LspFeatures.Doc doc = featureDoc(params);
                int[] position = positionOf(params);
                respond(out, id, doc == null ? List.of()
                        : com.uniyaml.lsp.LspNavigation.references(doc, position[0], position[1]));
            }
            case "textDocument/documentLink" -> respond(out, id,
                    com.uniyaml.lsp.LspNavigation.documentLinks(featureDoc(params)));
            case "textDocument/inlayHint" -> respond(out, id,
                    com.uniyaml.lsp.LspNavigation.inlayHints(featureDoc(params)));
            case "textDocument/codeLens" -> respond(out, id,
                    com.uniyaml.lsp.LspNavigation.codeLenses(featureDoc(params)));
            case "textDocument/selectionRange" -> {
                LspFeatures.Doc doc = featureDoc(params);
                List<int[]> positions = new ArrayList<>();
                if (params.get("positions") instanceof List<?> list) {
                    for (Object item : list) {
                        if (item instanceof Map<?, ?> position) {
                            int line = position.get("line") instanceof Number number
                                    ? number.intValue() : 0;
                            int character = position.get("character") instanceof Number number
                                    ? number.intValue() : 0;
                            positions.add(new int[]{line, character});
                        }
                    }
                }
                respond(out, id, doc == null ? List.of()
                        : com.uniyaml.lsp.LspNavigation.selectionRanges(doc, positions));
            }
            case "textDocument/formatting" -> {
                LspFeatures.Doc doc = featureDoc(params);
                respond(out, id, doc == null ? List.of()
                        : com.uniyaml.lsp.LspNavigation.whitespaceEdits(doc));
            }
            case "textDocument/diagnostic" -> {
                LspFeatures.Doc doc = featureDoc(params);
                if (doc == null) {
                    respond(out, id, Map.of("kind", "full", "items", List.of()));
                } else {
                    CompiledScript compiled = new ScriptCompiler(REGISTRY)
                            .compile(new SourceFile(doc.path(), doc.text()));
                    List<Diagnostic> pulled = new ArrayList<>(compiled.diagnostics());
                    pulled.addAll(RecipeInfo.diagnostics(
                            new SourceFile(doc.path(), doc.text())));
                    if (isIncludedFragment(doc.path())) {
                        pulled.removeIf(d -> "UY007".equals(d.code()));
                    }
                    respond(out, id, Map.of("kind", "full",
                            "items", diagnosticItems(pulled)));
                }
            }
            case "workspace/symbol" -> {
                String query = params.get("query") instanceof String value ? value : "";
                Path scripts = ROOT == null ? null : ROOT.resolve("config/uniyaml/scripts");
                respond(out, id, com.uniyaml.lsp.LspNavigation.workspaceSymbols(scripts, query));
            }
            case "textDocument/codeAction" -> {
                try {
                    codeActions(out, id, params);
                } catch (Exception e) {
                    System.err.println("uniyaml-lsp codeAction: " + e);
                    respond(out, id, List.of());
                }
            }
            default -> {
                if (id != null) {
                    respond(out, id, null);
                }
            }
        }
    }

    // ---------------------------------------------------------------- 诊断

    private static boolean isIncludedFragment(Path target) {
        if (ROOT == null || target == null) {
            return false;
        }
        Path scripts = ROOT.resolve("config/uniyaml/scripts");
        if (!Files.isDirectory(scripts)) {
            return false;
        }
        Path normalized = target.toAbsolutePath().normalize();
        try (var stream = Files.walk(scripts, 6)) {
            for (Path file : stream.filter(path -> path.toString().endsWith(".yaml")
                    || path.toString().endsWith(".yml")).toList()) {
                if (file.toAbsolutePath().normalize().equals(normalized)) {
                    continue;
                }
                String text;
                try {
                    text = Files.readString(file, StandardCharsets.UTF_8);
                } catch (Exception ignored) {
                    continue;
                }
                var matcher = java.util.regex.Pattern.compile(
                        "!include\\s+[\"']?([^\"'\\s]+)").matcher(text);
                while (matcher.find()) {
                    Path resolved = com.uniyaml.lsp.LspFeatures.resolveCompositionPath(
                            file, matcher.group(1));
                    if (resolved != null && resolved.toAbsolutePath().normalize().toString()
                            .equalsIgnoreCase(normalized.toString())) {
                        return true;
                    }
                }
            }
        } catch (Exception ignored) {
            return false;
        }
        return false;
    }
    private static void publish(OutputStream out, Map<?, ?> params) throws IOException {
        Document document = document(params);
        if (document == null) {
            return;
        }

        DOCUMENTS.put(document.uri, document.text);
        loadSnapshotIfChanged();
        prepareDeclaredIds(document);
        com.uniyaml.core.recipe.RecipeSpans.INSTANCE.clear();
        // 单文档内也可能定义 _templates，先收集再编译，否则 template: 会被当成未知字段
        var templateStore = new com.uniyaml.core.template.TemplateStore();
        var templateDiagnostics = new ArrayList<Diagnostic>();
        try {
            var parsed = com.uniyaml.core.YamlReader.read(
                    new SourceFile(document.path, document.text));
            if (parsed.root() != null) {
                templateStore.collect(parsed.root(), templateDiagnostics);
            }
        } catch (Exception ignored) {
            // 解析失败交给编译器报
        }
        var compiled = new ScriptCompiler(REGISTRY)
                .withTemplates(templateStore)
                .compile(new SourceFile(document.path, document.text));
        List<Diagnostic> diagnostics = new ArrayList<>(compiled.diagnostics());
        diagnostics.addAll(templateDiagnostics);
        diagnostics.addAll(RecipeInfo.diagnostics(
                new SourceFile(document.path, document.text)));

        List<Instruction> instructions = compiled.instructions();

        // 与游戏内同一套"生成期"检查：重复定义等（UY028）也在编辑器里出现
        List<Diagnostic> emitDiagnostics = new ArrayList<>();
        com.uniyaml.core.DatapackEmitter.emit(instructions, emitDiagnostics);
        diagnostics.addAll(emitDiagnostics);
        if (isIncludedFragment(document.path)) {
            // include 片段允许根节点是列表，不按独立脚本报 UY007
            diagnostics.removeIf(d -> "UY007".equals(d.code()));
        }

        if (TopologyBaseline.INSTANCE.loaded()) {
            Map<String, String> generated = new LinkedHashMap<>();
            for (Instruction instruction : instructions) {
                if ("recipes".equals(instruction.directive())
                        && instruction.value() instanceof Map<?, ?> map) {
                    map.forEach((key, value) -> generated.put(String.valueOf(key), String.valueOf(value)));
                }
            }
            SourceSpan anchor = anchorOf(instructions, document.path);
            diagnostics.addAll(TopologyAnalyzer.analyze(
                    TopologyBaseline.INSTANCE.entries(),
                    RecipeGraphEntries.fromPack(generated),
                    filtersOf(instructions), anchor, topologyOf(instructions)));
        }

        // include/extends 的错误可能落在别的文件：按 span.file 分组发，别把行号套到根文件上
        Map<String, List<Diagnostic>> grouped = new LinkedHashMap<>();
        for (Diagnostic diagnostic : diagnostics) {
            Path file = diagnostic.span() == null ? document.path : diagnostic.span().file();
            String uri = file == null ? document.uri
                    : (file.toAbsolutePath().normalize()
                    .equals(document.path.toAbsolutePath().normalize())
                            ? document.uri : file.toUri().toString());
            grouped.computeIfAbsent(uri, key -> new ArrayList<>()).add(diagnostic);
        }
        for (Map.Entry<String, List<Diagnostic>> group : grouped.entrySet()) {
            List<Object> items = new ArrayList<>();
            for (Diagnostic diagnostic : group.getValue()) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("range", range(diagnostic.span()));
                item.put("severity", diagnostic.severity() == com.uniyaml.core.Severity.INFO
                    ? 3 : (diagnostic.isError() ? 1 : 2));
                item.put("code", diagnostic.code());
                item.put("source", "uniyaml");
                item.put("message", diagnostic.hint() == null || diagnostic.hint().isBlank()
                        ? diagnostic.message()
                        : diagnostic.message() + "\n" + diagnostic.hint());
                items.add(item);
            }
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("uri", group.getKey());
            payload.put("diagnostics", items);
            notify(out, "textDocument/publishDiagnostics", payload);
        }
        for (String previous : PUBLISHED_FILES) {
            if (!grouped.containsKey(previous)) {
                Map<String, Object> payload = new LinkedHashMap<>();
                payload.put("uri", previous);
                payload.put("diagnostics", List.of());
                notify(out, "textDocument/publishDiagnostics", payload);
            }
        }
        PUBLISHED_FILES.clear();
        PUBLISHED_FILES.addAll(grouped.keySet());
    }

    /** initialized 时先扫一遍 scripts，让未打开的文件也有诊断。 */
    private static void publishWorkspace(OutputStream out) throws IOException {
        Path scripts = ROOT == null ? null : ROOT.resolve("config/uniyaml/scripts");
        if (scripts == null || !java.nio.file.Files.isDirectory(scripts)) {
            return;
        }
        java.util.List<Path> files = new java.util.ArrayList<>();
        try (var stream = java.nio.file.Files.walk(scripts, 6)) {
            stream.filter(path -> path.toString().endsWith(".yaml")
                            || path.toString().endsWith(".yml"))
                    .limit(500)
                    .forEach(files::add);
        } catch (Exception e) {
            return;
        }
        for (Path file : files) {
            String text;
            try {
                text = java.nio.file.Files.readString(file, StandardCharsets.UTF_8);
            } catch (Exception e) {
                continue;
            }
            CompiledScript compiled = new ScriptCompiler(REGISTRY)
                    .compile(new SourceFile(file, text));
            List<Diagnostic> allDiagnostics = new ArrayList<>(compiled.diagnostics());
            Path normalized = file.toAbsolutePath().normalize();
            for (Map.Entry<String, List<com.uniyaml.lsp.WorkspaceIndex.Declaration>> entry
                    : com.uniyaml.lsp.WorkspaceIndex.INSTANCE.all().entrySet()) {
                if (entry.getValue().size() <= 1) {
                    continue;
                }
                for (com.uniyaml.lsp.WorkspaceIndex.Declaration declaration : entry.getValue()) {
                    if (declaration.file().toAbsolutePath().normalize().equals(normalized)) {
                        allDiagnostics.add(Diagnostic.warning("UY028", declaration.keySpan(),
                                "id `" + entry.getKey() + "` 在多个文件中重复声明（"
                                        + entry.getValue().size() + L10n.tr(" 处）", " place(s)"))
                                .withHint(L10n.tr("工作区里同名 id 会互相覆盖，建议只保留一个声明",
                                        "The same id declared in several files overrides itself; keep one declaration")));
                    }
                }
            }
            Map<String, List<Diagnostic>> grouped = new LinkedHashMap<>();
            for (Diagnostic diagnostic : allDiagnostics) {
                Path source = diagnostic.span() == null || diagnostic.span().file() == null
                        ? file : diagnostic.span().file();
                grouped.computeIfAbsent(source.toUri().toString(),
                        key -> new ArrayList<>()).add(diagnostic);
            }
            if (grouped.isEmpty()) {
                grouped.put(file.toUri().toString(), List.of());
            }
            for (Map.Entry<String, List<Diagnostic>> group : grouped.entrySet()) {
                Map<String, Object> payload = new LinkedHashMap<>();
                payload.put("uri", group.getKey());
                payload.put("diagnostics", diagnosticItems(group.getValue()));
                notify(out, "textDocument/publishDiagnostics", payload);
            }
        }
    }

    private static List<Object> diagnosticItems(List<Diagnostic> diagnostics) {
        List<Object> items = new ArrayList<>();
        for (Diagnostic diagnostic : diagnostics) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("range", range(diagnostic.span()));
            item.put("severity", diagnostic.severity() == com.uniyaml.core.Severity.INFO
                    ? 3 : (diagnostic.isError() ? 1 : 2));
            item.put("code", diagnostic.code());
            item.put("source", "uniyaml");
            item.put("message", diagnostic.hint() == null || diagnostic.hint().isBlank()
                    ? diagnostic.message()
                    : diagnostic.message() + "\n" + diagnostic.hint());
            items.add(item);
        }
        return items;
    }

    // ---------------------------------------------------------------- 上下文刷新

    private static void refreshWorkspaceIds() {
        Path scripts = ROOT == null ? null : ROOT.resolve("config/uniyaml/scripts");
        workspaceIds = com.uniyaml.core.registry.DeclaredIds.scan(scripts);
        com.uniyaml.lsp.WorkspaceIndex.INSTANCE.refresh(scripts);
    }

    /** 脚本目录的声明 + 当前文档（可能未保存）的声明，一起喂给引用检查。 */
    private static void prepareDeclaredIds(Document document) {
        var base = workspaceIds;
        java.util.Set<String> items = new java.util.LinkedHashSet<>(base.items());
        java.util.Set<String> blocks = new java.util.LinkedHashSet<>(base.blocks());
        java.util.Set<String> tags = new java.util.LinkedHashSet<>(base.tags());
        com.uniyaml.core.registry.DeclaredIds ids = com.uniyaml.core.registry.DeclaredIds.INSTANCE;
        ids.replace(items, blocks, tags);
        ids.addFromText(document.path, document.text);
    }

    /** registry.json / recipes.json / contracts 变了才重读（大文件，不能每次按键都读）。 */
    private static void loadSnapshotIfChanged() {
        if (ROOT == null) {
            return;
        }
        Path registry = ROOT.resolve("config/uniyaml/registry.json");
        long registryTime = mtime(registry);
        if (registryTime >= 0 && registryTime != registryMtime) {
            com.uniyaml.core.registry.RegistrySnapshot.INSTANCE.load(registry);
            registryMtime = registryTime;
        }

        Path recipes = recipesFile != null ? recipesFile : ROOT.resolve("config/uniyaml/recipes.json");
        long recipesTime = mtime(recipes);
        if (recipesTime >= 0 && recipesTime != recipesMtime) {
            TopologyBaseline.INSTANCE.load(recipes);
            recipesMtime = recipesTime;
        }

        Path contractsDir = ROOT.resolve("config/uniyaml/contracts");
        // 目录签名而不是目录 mtime：/uniyaml probe all 是"覆盖已有文件"，
        // 目录 mtime 不会变，只看它会让编辑器一直用旧契约。
        long contractsTime = dirSignature(contractsDir);
        if (contractsTime >= 0 && contractsTime != contractsMtime) {
            ContractLibrary.INSTANCE.load(contractsDir);
            contractsMtime = contractsTime;
        }

        // 物品显示名（服务端英文 / 客户端本地化）
        com.uniyaml.core.registry.ItemNames.INSTANCE.loadIfChanged(ROOT.resolve("config/uniyaml"));
        com.uniyaml.core.registry.UniverseSnapshot.INSTANCE
                .load(ROOT.resolve("config/uniyaml/universe.json"));
        com.uniyaml.core.registry.ClientAssetsSnapshot.INSTANCE
                .load(ROOT.resolve("config/uniyaml/client.json"));
    }

    private static long mtime(Path path) {
        try {
            return Files.getLastModifiedTime(path).toMillis();
        } catch (Exception e) {
            return -1;
        }
    }

    /**
     * 目录签名：目录 mtime + 文件数 + 最新文件 mtime。
     *
     * <p>只看目录 mtime 的话，"覆盖写已有文件"（{@code /uniyaml probe all}）不会被发现，
     * 编辑器会一直用旧契约。</p>
     */
    private static long dirSignature(Path dir) {
        if (dir == null) {
            return -1;
        }
        long newest = -1;
        int count = 0;
        try (var stream = Files.list(dir)) {
            for (Path path : (Iterable<Path>) stream::iterator) {
                long time = mtime(path);
                if (time > newest) {
                    newest = time;
                }
                count++;
            }
        } catch (Exception e) {
            return mtime(dir);
        }
        return mtime(dir) * 31 + newest * 17 + count;
    }

    private record Document(String uri, Path path, String text) {
    }

    private static Document document(Map<?, ?> params) {
        Object raw = params.get("textDocument");
        if (!(raw instanceof Map<?, ?> textDocument)) {
            return null;
        }
        String uri = textDocument.get("uri") instanceof String text ? text : null;
        if (uri == null) {
            return null;
        }
        String text = textDocument.get("text") instanceof String value ? value : null;
        if (text == null && params.get("contentChanges") instanceof List<?> changes
                && !changes.isEmpty() && changes.get(changes.size() - 1) instanceof Map<?, ?> change
                && change.get("text") instanceof String value) {
            text = value;
        }
        if (text == null) {
            return null;
        }
        return new Document(uri, pathOf(uri), text);
    }

    private static Path pathOf(String uri) {
        try {
            return Path.of(URI.create(uri));
        } catch (Exception e) {
            return Path.of(uri);
        }
    }

    private static Map<String, Object> range(SourceSpan span) {
        Map<String, Object> start = new LinkedHashMap<>();
        start.put("line", Math.max(0, span.startLine() - 1));
        start.put("character", Math.max(0, span.startColumn() - 1));
        Map<String, Object> end = new LinkedHashMap<>();
        end.put("line", Math.max(0, span.endLine() - 1));
        end.put("character", Math.max(0, span.endColumn() - 1));
        Map<String, Object> range = new LinkedHashMap<>();
        range.put("start", start);
        range.put("end", end);
        return range;
    }

    private static SourceSpan anchorOf(List<Instruction> instructions, Path path) {
        for (Instruction instruction : instructions) {
            if ("recipes".equals(instruction.directive())) {
                return instruction.span();
            }
        }
        return new SourceSpan(path, 1, 1, 1, 1);
    }

    private static List<RecipeFilter> filtersOf(List<Instruction> instructions) {
        List<RecipeFilter> filters = new ArrayList<>();
        for (Instruction instruction : instructions) {
            if ("recipe_remove".equals(instruction.directive())
                    && instruction.value() instanceof List<?> list) {
                for (Object item : list) {
                    if (item instanceof RecipeFilter filter) {
                        filters.add(filter);
                    }
                }
            }
        }
        return filters;
    }

    private static TopologyConfig topologyOf(List<Instruction> instructions) {
        for (Instruction instruction : instructions) {
            if ("topology".equals(instruction.directive())
                    && instruction.value() instanceof TopologyConfig config) {
                return config;
            }
        }
        return TopologyConfig.empty();
    }

    // ---------------------------------------------------------------- 快速修复

    /**
     * Code Action：把拓扑诊断变成"一键接受影响"。
     * 客户端把当前诊断发过来，我们只根据 code 和文档内容生成最小编辑。
     */
    private static void codeActions(OutputStream out, Object id, Map<?, ?> params) throws IOException {
        Map<?, ?> textDocument = params.get("textDocument") instanceof Map<?, ?> map ? map : Map.of();
        String uri = textDocument.get("uri") instanceof String text ? text : "";
        String document = DOCUMENTS.getOrDefault(uri, "");
        List<String> lines = List.of(document.split("\n", -1));

        List<Object> actions = new ArrayList<>();
        Object rawDiagnostics = params.get("context") instanceof Map<?, ?> context
                ? context.get("diagnostics") : null;
        if (!(rawDiagnostics instanceof List<?> list)) {
            respond(out, id, actions);
            return;
        }

        for (Object raw : list) {
            if (!(raw instanceof Map<?, ?> diagnostic)) {
                continue;
            }
            String code = diagnostic.get("code") instanceof String text ? text : "";
            String message = diagnostic.get("message") instanceof String text ? text : "";
            int[] range = rangeOf(diagnostic);
            int line = range[0];
            if ("UY042".equals(code)) {
                String indent = indentOf(lines, line);
                int column = line < lines.size() ? lines.get(line).length() : 0;
                actions.add(action(L10n.tr("标记为有意：allow_orphans: true", "Mark as intentional: allow_orphans: true"), uri, line, column,
                        "\n" + indent + "  allow_orphans: true", diagnostic));
            } else if ("UY043".equals(code)) {
                String items = cycleItems(message);
                boolean hasTopology = document.contains("\ntopology:") || document.startsWith("topology:");
                if (!items.isEmpty() && !hasTopology) {
                    String block = "\ntopology:\n  allowed_cycles:\n    - [" + items + "]\n";
                    int lastLine = Math.max(0, lines.size() - 1);
                    int column = lines.isEmpty() ? 0 : lines.get(lastLine).length();
                    actions.add(action(L10n.tr("允许这个循环（写入 topology.allowed_cycles）", "Allow this cycle (writes topology.allowed_cycles)"), uri,
                            lastLine, column, block, diagnostic));
                }
            }
            if ("UY028".equals(code)) {
                Map<String, Object> action = new LinkedHashMap<>();
                action.put("title", L10n.tr("重命名这个声明", "Rename this declaration"));
                action.put("kind", "quickfix");
                action.put("diagnostics", List.of(diagnostic));
                action.put("command", Map.of(
                        "title", L10n.tr("重命名这个声明", "Rename this declaration"),
                        "command", "uniyaml.renameAt",
                        "arguments", List.of(uri, line, range[1])));
                actions.add(action);
            }
            if ("UY110".equals(code)) {
                String missing = betweenBackticks(message);
                if (missing != null && !missing.isBlank()) {
                    Map<String, Object> action = new LinkedHashMap<>();
                    action.put("title", L10n.tr("创建文件 `", "Create file `") + missing + "`");
                    action.put("kind", "quickfix");
                    action.put("diagnostics", List.of(diagnostic));
                    action.put("command", Map.of(
                            "title", L10n.tr("创建文件 `", "Create file `") + missing + "`",
                            "command", "uniyaml.createIncludeFile",
                            "arguments", List.of(uri, missing)));
                    actions.add(action);
                }
            }
            // 其余诊断走通用修复规则（数据包路径/形状、缺字段、引用、枚举、引号…）
            for (com.uniyaml.core.QuickFixer.Fix fix : com.uniyaml.core.QuickFixer.fixes(
                    document, code, range[0], range[1], range[2], range[3], message)) {
                actions.add(actionRange(fix.title(), uri, fix, diagnostic));
            }
        }

        respond(out, id, actions);
    }

    private static int startLine(Map<?, ?> diagnostic) {
        if (diagnostic.get("range") instanceof Map<?, ?> range
                && range.get("start") instanceof Map<?, ?> start
                && start.get("line") instanceof Number number) {
            return number.intValue();
        }
        return 0;
    }

    private static String indentOf(List<String> lines, int line) {
        if (line < 0 || line >= lines.size()) {
            return "";
        }
        String text = lines.get(line);
        int index = 0;
        while (index < text.length() && Character.isWhitespace(text.charAt(index))) {
            index++;
        }
        return text.substring(0, index);
    }

    private static String cycleItems(String message) {
        String marker = L10n.tr("循环依赖: ", "Circular dependency: ");
        int index = message.indexOf(marker);
        if (index < 0) {
            return "";
        }
        return message.substring(index + marker.length()).replace(" ⇄ ", ", ").trim();
    }

    private static int[] rangeOf(Map<?, ?> diagnostic) {
        int[] range = {0, 0, 0, 0};
        if (diagnostic.get("range") instanceof Map<?, ?> node) {
            if (node.get("start") instanceof Map<?, ?> start) {
                range[0] = intOf(start, "line");
                range[1] = intOf(start, "character");
            }
            if (node.get("end") instanceof Map<?, ?> end) {
                range[2] = intOf(end, "line");
                range[3] = intOf(end, "character");
            }
        }
        return range;
    }

    private static int intOf(Map<?, ?> map, String key) {
        return map.get(key) instanceof Number number ? number.intValue() : 0;
    }

    private static Map<String, Object> actionRange(String title, String uri,
                                                   com.uniyaml.core.QuickFixer.Fix fix,
                                                   Map<?, ?> diagnostic) {
        Map<String, Object> start = Map.of("line", fix.startLine(), "character", fix.startColumn());
        Map<String, Object> end = Map.of("line", fix.endLine(), "character", fix.endColumn());
        Map<String, Object> edit = Map.of("range", Map.of("start", start, "end", end),
                "newText", fix.newText());
        Map<String, Object> changes = Map.of(uri, List.of(edit));
        Map<String, Object> action = new LinkedHashMap<>();
        action.put("title", title);
        action.put("kind", "quickfix");
        action.put("edit", Map.of("changes", changes));
        action.put("diagnostics", List.of(diagnostic));
        return action;
    }

    private static String betweenBackticks(String message) {
        int start = message.indexOf((char) 96);
        int end = start < 0 ? -1 : message.indexOf((char) 96, start + 1);
        return start < 0 || end < 0 ? null : message.substring(start + 1, end);
    }

    private static Map<String, Object> action(String title, String uri, int line, int character,
                                              String newText, Map<?, ?> diagnostic) {
        Map<String, Object> position = Map.of("line", line, "character", character);
        Map<String, Object> range = Map.of("start", position, "end", position);
        Map<String, Object> edit = Map.of("range", range, "newText", newText);
        Map<String, Object> changes = Map.of(uri, List.of(edit));
        Map<String, Object> action = new LinkedHashMap<>();
        action.put("title", title);
        action.put("kind", "quickfix");
        action.put("edit", Map.of("changes", changes));
        action.put("diagnostics", List.of(diagnostic));
        return action;
    }
    // ---------------------------------------------------------------- 补全

    private static void complete(OutputStream out, Object id, Map<?, ?> params) throws IOException {
        LspFeatures.Doc doc = featureDoc(params);
        if (doc == null) {
            respond(out, id, List.of());
            return;
        }
        int[] position = positionOf(params);
        respond(out, id, Map.of("isIncomplete", true,
                "items", LspFeatures.completion(doc, position[0], position[1], ROOT)));
    }

    private static void hoverRequest(OutputStream out, Object id, Map<?, ?> params)
            throws IOException {
        try {
            LspFeatures.Doc doc = featureDoc(params);
            if (doc == null) {
                respond(out, id, null);
                return;
            }
            int[] position = positionOf(params);
            respond(out, id, LspFeatures.hover(doc, position[0], position[1], ROOT));
        } catch (Exception e) {
            System.err.println("uniyaml-lsp hover: " + e);
            respond(out, id, null);
        }
    }

    private static void definitionRequest(OutputStream out, Object id, Map<?, ?> params)
            throws IOException {
        try {
            LspFeatures.Doc doc = featureDoc(params);
            if (doc == null) {
                respond(out, id, List.of());
                return;
            }
            int[] position = positionOf(params);
            List<Object> found = LspFeatures.definition(doc, position[0], position[1], ROOT);
            if (found.isEmpty()) {
                String line = position[0] < doc.lines().size() ? doc.lines().get(position[0]) : "";
                String token = LspFeatures.tokenAt(line, position[1]);
                List<com.uniyaml.lsp.WorkspaceIndex.Declaration> declarations =
                        com.uniyaml.lsp.WorkspaceIndex.INSTANCE.declarations(token);
                found = declarations.stream()
                        .<Object>map(com.uniyaml.lsp.WorkspaceIndex::location)
                        .collect(java.util.stream.Collectors.toList());
            }
            respond(out, id, found);
        } catch (Exception e) {
            System.err.println("uniyaml-lsp definition: " + e);
            respond(out, id, List.of());
        }
    }

    private static LspFeatures.Doc featureDoc(Map<?, ?> params) {
        Document document = document(params);
        if (document != null) {
            return new LspFeatures.Doc(document.uri, document.path, document.text);
        }
        // completion/hover/definition 不带文本，从已打开文档里取
        if (params.get("textDocument") instanceof Map<?, ?> textDocument
                && textDocument.get("uri") instanceof String uri) {
            String text = DOCUMENTS.get(uri);
            if (text == null) {
                return null;
            }
            return new LspFeatures.Doc(uri, pathOf(uri), text);
        }
        return null;
    }

    private static int[] positionOf(Map<?, ?> params) {
        if (params.get("position") instanceof Map<?, ?> position) {
            int line = position.get("line") instanceof Number number ? number.intValue() : 0;
            int character = position.get("character") instanceof Number number
                    ? number.intValue() : 0;
            return new int[]{line, character};
        }
        return new int[]{0, 0};
    }

    /** 真实示例的原始 JSON（来自本地 recipes.json；补上条目上的 type）。 */
    private static void recipeJson(OutputStream out, Object id, Map<?, ?> params) throws IOException {
        String recipeId = String.valueOf(params.get("id"));
        var baseline = com.uniyaml.core.topology.TopologyBaseline.INSTANCE;
        String type = baseline.type(recipeId);
        String json = baseline.json(recipeId);
        if (json == null) {
            respond(out, id, Map.of("json", ""));
            return;
        }
        Object parsed = com.uniyaml.core.contract.ContractValidator.read(json);
        if (parsed instanceof Map<?, ?> map) {
            Map<String, Object> full = new java.util.LinkedHashMap<>();
            full.put("type", type == null ? "" : type);
            map.forEach((key, value) -> full.put(String.valueOf(key), value));
            respond(out, id, Map.of("json", com.uniyaml.core.JsonCanonical.write(full)));
        } else {
            respond(out, id, Map.of("json", json));
        }
    }

    /** 真实示例转成 YAML 的配方体（不含 type 行）。 */
    private static void recipeTemplate(OutputStream out, Object id, Map<?, ?> params) throws IOException {
        String recipeId = String.valueOf(params.get("id"));
        var baseline = com.uniyaml.core.topology.TopologyBaseline.INSTANCE;
        String json = baseline.json(recipeId);
        String type = baseline.type(recipeId);
        if (json == null || json.isBlank()) {
            respond(out, id, Map.of("type", "", "fields", java.util.List.of()));
            return;
        }
        Object parsed = com.uniyaml.core.contract.ContractValidator.read(json);
        if (!(parsed instanceof Map<?, ?> map)) {
            respond(out, id, Map.of("type", "", "fields", java.util.List.of()));
            return;
        }
        respond(out, id, Map.of(
                "type", type == null ? String.valueOf(map.get("type")) : type,
                "fields", com.uniyaml.core.JsonToYaml.recipeBody(map)));
    }

    /** 语义高亮：命名空间 id / 键 / 数字 / 类型 id。 */
    private static void semanticTokens(OutputStream out, Object id, Map<?, ?> params) throws IOException {
        LspFeatures.Doc doc = featureDoc(params);
        respond(out, id, doc == null ? Map.of("data", List.of())
                : LspNavigation.semanticTokens(doc));
    }

    private static Map<String, Object> serverCapabilities() {
        Map<String, Object> capabilities = new LinkedHashMap<>();
        capabilities.put("textDocumentSync", 1);
        capabilities.put("completionProvider", Map.of("triggerCharacters",
                List.of(" ", ":", "$", "{", "/", ".")));
        capabilities.put("hoverProvider", true);
        capabilities.put("definitionProvider", true);
        capabilities.put("documentSymbolProvider", true);
        capabilities.put("foldingRangeProvider", true);
        capabilities.put("documentHighlightProvider", true);
        capabilities.put("referencesProvider", true);
        capabilities.put("renameProvider", Map.of("prepareProvider", true));
        capabilities.put("codeActionProvider", true);
        capabilities.put("documentLinkProvider", Map.of("resolveProvider", false));
        capabilities.put("inlayHintProvider", true);
        capabilities.put("codeLensProvider", Map.of("resolveProvider", false));
        capabilities.put("selectionRangeProvider", true);
        capabilities.put("documentFormattingProvider", true);
        capabilities.put("diagnosticProvider", Map.of(
                "interFileDependencies", false,
                "workspaceDiagnostics", false));
        capabilities.put("workspaceSymbolProvider", true);
        capabilities.put("semanticTokensProvider", Map.of(
                "legend", Map.of(
                        "tokenTypes", List.of("namespace", "property", "number", "keyword"),
                        "tokenModifiers", List.of()),
                "full", true));
        return capabilities;
    }

    private static void respond(OutputStream out, Object id, Object result) throws IOException {
        Map<String, Object> message = new LinkedHashMap<>();
        message.put("jsonrpc", "2.0");
        message.put("id", id);
        message.put("result", result);
        send(out, message);
    }

    private static void notify(OutputStream out, String method, Object params) throws IOException {
        Map<String, Object> message = new LinkedHashMap<>();
        message.put("jsonrpc", "2.0");
        message.put("method", method);
        message.put("params", params);
        send(out, message);
    }

    private static void send(OutputStream out, Map<String, Object> message) throws IOException {
        String json = compactJson(message);
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        out.write(("Content-Length: " + bytes.length + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(bytes);
        out.flush();
    }

    /** 紧凑 JSON（诊断量大，省字节）。 */
    private static String compactJson(Object value) {
        StringBuilder out = new StringBuilder();
        writeCompact(value, out);
        return out.toString();
    }

    @SuppressWarnings("unchecked")
    private static void writeCompact(Object value, StringBuilder out) {
        if (value instanceof Map<?, ?> map) {
            out.append('{');
            boolean first = true;
            for (var entry : map.entrySet()) {
                if (!first) {
                    out.append(',');
                }
                first = false;
                out.append(JsonWriter.quote(String.valueOf(entry.getKey()))).append(':');
                writeCompact(entry.getValue(), out);
            }
            out.append('}');
            return;
        }
        if (value instanceof List<?> list) {
            out.append('[');
            for (int i = 0; i < list.size(); i++) {
                if (i > 0) {
                    out.append(',');
                }
                writeCompact(list.get(i), out);
            }
            out.append(']');
            return;
        }
        if (value instanceof Number || value instanceof Boolean) {
            out.append(value);
            return;
        }
        if (value == null) {
            out.append("null");
            return;
        }
        out.append(JsonWriter.quote(String.valueOf(value)));
    }
}
