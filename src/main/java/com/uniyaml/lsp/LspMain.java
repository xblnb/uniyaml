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

/** JSON-RPC entry point of the language server. */
public final class LspMain {

    private static Path recipesFile;
    private static Path ROOT;
    private static final Map<String, String> DOCUMENTS = com.uniyaml.lsp.LspDocuments.ALL;
    private static final java.util.Set<String> PUBLISHED_FILES = new java.util.LinkedHashSet<>();
    private static final DirectiveRegistry REGISTRY = DirectiveRegistry.builtin();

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
                // A single bad message must not kill the server.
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
            // Re-read snapshots and re-diagnose without saving or restarting the editor.
            case "workspace/didChangeWatchedFiles" -> {
                refreshWorkspaceIds();
                loadSnapshotIfChanged();
                publishWorkspace(out);
            }
            case "textDocument/completion" -> complete(out, id, params);
            case "textDocument/semanticTokens/full" -> semanticTokens(out, id, params);
            case "textDocument/semanticTokens/range" -> semanticTokensInRange(out, id, params);
            // Lazy resolve. Every item, action and hint we send is already complete, so
            // answering with the item itself is the correct "nothing more to resolve".
            case "completionItem/resolve", "codeAction/resolve", "inlayHint/resolve" ->
                    respond(out, id, params.isEmpty() ? null : params);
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
            case "textDocument/rangeFormatting" -> {
                LspFeatures.Doc doc = featureDoc(params);
                int[] lines = lineRangeOf(params);
                respond(out, id, doc == null ? List.of()
                        : com.uniyaml.lsp.LspNavigation.whitespaceEdits(doc, lines[0], lines[1]));
            }
            case "textDocument/onTypeFormatting" -> {
                LspFeatures.Doc doc = featureDoc(params);
                int[] position = positionOf(params);
                respond(out, id, doc == null ? List.of()
                        : com.uniyaml.lsp.LspNavigation.onTypeIndent(doc, position[0], position[1]));
            }
            case "textDocument/diagnostic" -> {
                LspFeatures.Doc doc = featureDoc(params);
                if (doc == null) {
                    respond(out, id, Map.of("kind", "full", "items", List.of()));
                } else {
                    respond(out, id, Map.of("kind", "full",
                            "items", diagnosticItems(compileForReport(doc.path(), doc.text()))));
                }
            }
            case "workspace/diagnostic" -> workspaceDiagnostics(out, id, params);
            case "workspace/willRenameFiles" -> respond(out, id, renameFiles(params));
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
        // A document may define _templates; collect them first or template: looks unknown.
        var templateStore = new com.uniyaml.core.template.TemplateStore();
        var templateDiagnostics = new ArrayList<Diagnostic>();
        try {
            var parsed = com.uniyaml.core.YamlReader.read(
                    new SourceFile(document.path, document.text));
            if (parsed.root() != null) {
                templateStore.collect(parsed.root(), templateDiagnostics);
            }
        } catch (Exception ignored) {
        }
        var compiled = new ScriptCompiler(REGISTRY)
                .withTemplates(templateStore)
                .compile(new SourceFile(document.path, document.text));
        List<Diagnostic> diagnostics = new ArrayList<>(compiled.diagnostics());
        diagnostics.addAll(templateDiagnostics);
        diagnostics.addAll(RecipeInfo.diagnostics(
                new SourceFile(document.path, document.text)));

        List<Instruction> instructions = compiled.instructions();

        List<Diagnostic> emitDiagnostics = new ArrayList<>();
        com.uniyaml.core.DatapackEmitter.emit(instructions, emitDiagnostics);
        diagnostics.addAll(emitDiagnostics);
        if (isIncludedFragment(document.path)) {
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


    private static void refreshWorkspaceIds() {
        Path scripts = ROOT == null ? null : ROOT.resolve("config/uniyaml/scripts");
        workspaceIds = com.uniyaml.core.registry.DeclaredIds.scan(scripts);
        com.uniyaml.lsp.WorkspaceIndex.INSTANCE.refresh(scripts);
    }

    private static void prepareDeclaredIds(Document document) {
        var base = workspaceIds;
        java.util.Set<String> items = new java.util.LinkedHashSet<>(base.items());
        java.util.Set<String> blocks = new java.util.LinkedHashSet<>(base.blocks());
        java.util.Set<String> tags = new java.util.LinkedHashSet<>(base.tags());
        com.uniyaml.core.registry.DeclaredIds ids = com.uniyaml.core.registry.DeclaredIds.INSTANCE;
        ids.replace(items, blocks, tags);
        ids.addFromText(document.path, document.text);
    }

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
        long contractsTime = dirSignature(contractsDir);
        if (contractsTime >= 0 && contractsTime != contractsMtime) {
            ContractLibrary.INSTANCE.load(contractsDir);
            contractsMtime = contractsTime;
        }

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
        if (params.get("textDocument") instanceof Map<?, ?> textDocument
                && textDocument.get("uri") instanceof String uri) {
            String text = DOCUMENTS.get(uri);
            if (text == null) {
                // Ctrl+Space can arrive before didOpen (e.g. an editor restored at
                // startup); read the file so completion and hover still work.
                text = readIfOnDisk(uri);
                if (text == null) {
                    return null;
                }
            }
            return new LspFeatures.Doc(uri, pathOf(uri), text);
        }
        return null;
    }

    private static String readIfOnDisk(String uri) {
        if (!uri.startsWith("file:")) {
            return null;
        }
        try {
            Path path = pathOf(uri);
            if (Files.isRegularFile(path)) {
                return Files.readString(path, StandardCharsets.UTF_8);
            }
        } catch (Exception ignored) {
            // unreadable file: treat it as unknown, not as an error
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

    /** Start and end line of `params.range`; an absent range means "the whole document". */
    private static int[] lineRangeOf(Map<?, ?> params) {
        int[] lines = {0, Integer.MAX_VALUE};
        if (params.get("range") instanceof Map<?, ?> range) {
            if (range.get("start") instanceof Map<?, ?> start) {
                lines[0] = intOf(start, "line");
            }
            if (range.get("end") instanceof Map<?, ?> end) {
                lines[1] = intOf(end, "line");
            }
        }
        return lines;
    }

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

    private static void semanticTokens(OutputStream out, Object id, Map<?, ?> params) throws IOException {
        LspFeatures.Doc doc = featureDoc(params);
        respond(out, id, doc == null ? Map.of("data", List.of())
                : LspNavigation.semanticTokens(doc));
    }

    private static void semanticTokensInRange(OutputStream out, Object id, Map<?, ?> params)
            throws IOException {
        LspFeatures.Doc doc = featureDoc(params);
        int[] lines = lineRangeOf(params);
        respond(out, id, doc == null ? Map.of("data", List.of())
                : LspNavigation.semanticTokens(doc, lines[0], lines[1]));
    }

    /**
     * The diagnostics for one file, shared by the pull request, the workspace pull and
     * the push path: an included fragment is a list, not a document, so UY007 is not
     * reported for it.
     */
    private static List<Diagnostic> compileForReport(Path path, String text) {
        CompiledScript compiled = new ScriptCompiler(REGISTRY)
                .compile(new SourceFile(path, text));
        List<Diagnostic> diagnostics = new ArrayList<>(compiled.diagnostics());
        diagnostics.addAll(RecipeInfo.diagnostics(new SourceFile(path, text)));
        if (isIncludedFragment(path)) {
            diagnostics.removeIf(d -> "UY007".equals(d.code()));
        }
        return diagnostics;
    }

    /**
     * Workspace-wide pull diagnostics: every open document plus the scripts on disk, so a
     * client that never saw a didOpen (fresh window, files outside the editor) still gets
     * the same verdicts.
     */
    private static void workspaceDiagnostics(OutputStream out, Object id, Map<?, ?> params)
            throws IOException {
        List<Object> reports = new ArrayList<>();
        java.util.Set<String> seen = new java.util.LinkedHashSet<>();
        for (Map.Entry<String, String> entry : DOCUMENTS.entrySet()) {
            // An unsaved buffer has no path to compile against; nothing to report yet.
            if (!entry.getKey().startsWith("file:")) {
                continue;
            }
            reports.add(workspaceReport(entry.getKey(), pathOf(entry.getKey()), entry.getValue()));
            seen.add(entry.getKey());
        }
        Path scripts = ROOT == null ? null : ROOT.resolve("config/uniyaml/scripts");
        if (scripts != null && Files.isDirectory(scripts)) {
            List<Path> files = new ArrayList<>();
            try (var stream = Files.walk(scripts, 6)) {
                stream.filter(path -> path.toString().endsWith(".yaml")
                                || path.toString().endsWith(".yml"))
                        .limit(500)
                        .forEach(files::add);
            } catch (Exception ignored) {
                // an unreadable script directory is answered with the open files only
            }
            for (Path file : files) {
                String uri = file.toUri().toString();
                if (seen.contains(uri)) {
                    continue;
                }
                String text;
                try {
                    text = Files.readString(file, StandardCharsets.UTF_8);
                } catch (Exception ignored) {
                    continue;
                }
                reports.add(workspaceReport(uri, file, text));
            }
        }
        respond(out, id, Map.of("items", reports));
    }

    private static Map<String, Object> workspaceReport(String uri, Path path, String text) {
        Map<String, Object> report = new LinkedHashMap<>();
        report.put("uri", uri);
        report.put("version", null);
        report.put("kind", "full");
        report.put("items", diagnosticItems(compileForReport(path, text)));
        return report;
    }

    /** `workspace/willRenameFiles`: rewrite the references that pointed at the old path. */
    private static Object renameFiles(Map<?, ?> params) {
        if (ROOT == null || !(params.get("files") instanceof List<?> files)) {
            return null;
        }
        Path scripts = ROOT.resolve("config/uniyaml/scripts");
        Map<String, List<Object>> changes = new LinkedHashMap<>();
        for (Object raw : files) {
            if (!(raw instanceof Map<?, ?> file)) {
                continue;
            }
            String oldUri = file.get("oldUri") instanceof String text ? text : null;
            String newUri = file.get("newUri") instanceof String text ? text : null;
            if (oldUri == null || newUri == null) {
                continue;
            }
            Object edit = LspNavigation.renameFileEdits(pathOf(oldUri), pathOf(newUri), scripts);
            if (edit instanceof Map<?, ?> map && map.get("changes") instanceof Map<?, ?> inner) {
                for (Map.Entry<?, ?> entry : inner.entrySet()) {
                    if (entry.getValue() instanceof List<?> edits) {
                        List<Object> target = changes.computeIfAbsent(
                                String.valueOf(entry.getKey()), key -> new ArrayList<>());
                        target.addAll(edits);
                    }
                }
            }
        }
        if (changes.isEmpty()) {
            return null;
        }
        Map<String, Object> workspaceEdit = new LinkedHashMap<>();
        workspaceEdit.put("changes", changes);
        return workspaceEdit;
    }

    private static Map<String, Object> serverCapabilities() {
        Map<String, Object> capabilities = new LinkedHashMap<>();
        capabilities.put("textDocumentSync", 1);
        capabilities.put("completionProvider", Map.of(
                "triggerCharacters", List.of(" ", ":", "$", "{", "/", "."),
                "resolveProvider", true));
        capabilities.put("hoverProvider", true);
        capabilities.put("definitionProvider", true);
        capabilities.put("documentSymbolProvider", true);
        capabilities.put("foldingRangeProvider", true);
        capabilities.put("documentHighlightProvider", true);
        capabilities.put("referencesProvider", true);
        capabilities.put("renameProvider", Map.of("prepareProvider", true));
        capabilities.put("codeActionProvider", Map.of("resolveProvider", true));
        capabilities.put("documentLinkProvider", Map.of("resolveProvider", false));
        capabilities.put("inlayHintProvider", Map.of("resolveProvider", true));
        capabilities.put("codeLensProvider", Map.of("resolveProvider", false));
        capabilities.put("selectionRangeProvider", true);
        capabilities.put("documentFormattingProvider", true);
        capabilities.put("documentRangeFormattingProvider", true);
        capabilities.put("documentOnTypeFormattingProvider",
                Map.of("firstTriggerCharacter", "\n"));
        capabilities.put("diagnosticProvider", Map.of(
                "interFileDependencies", false,
                "workspaceDiagnostics", true));
        capabilities.put("workspaceSymbolProvider", true);
        capabilities.put("workspace", Map.of("fileOperations", Map.of(
                "willRename", Map.of("filters", List.of(
                        Map.of("pattern", Map.of("glob", "**/*.{yaml,yml}")))))));
        capabilities.put("semanticTokensProvider", Map.of(
                "legend", Map.of(
                        "tokenTypes", List.of("namespace", "property", "number", "keyword"),
                        "tokenModifiers", List.of()),
                "full", true,
                "range", true));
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
