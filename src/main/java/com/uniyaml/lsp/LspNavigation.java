package com.uniyaml.lsp;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.uniyaml.core.SourceFile;
import com.uniyaml.core.SourceSpan;
import com.uniyaml.core.YamlEntry;
import com.uniyaml.core.YamlMap;
import com.uniyaml.core.YamlNode;
import com.uniyaml.core.YamlReader;
import com.uniyaml.core.YamlScalar;
import com.uniyaml.core.YamlSeq;

/** Definitions, references, rename, code lens and inlay hints. */
public final class LspNavigation {

    private static final Pattern NAMESPACED =
            Pattern.compile("#?[a-z0-9_.-]+:[a-z0-9_./-]+");
    private static final Pattern KEY = Pattern.compile("[A-Za-z0-9_.-]+");
    private static final Pattern COMPOSITION_REF = Pattern.compile(
            "^\\s*(?:[A-Za-z0-9_.-]+\\s*:\\s*)?(!include\\s+|(?:-\\s+)?extends\\s*:\\s*)([\"']?)([^\"'\\s]+)");
    private static final Pattern FUNCTION_CALL = Pattern.compile(
            "\\$\\{\\s*([a-z_][a-z0-9_]*\\s*\\([^}]*\\))\\s*\\}");

    private LspNavigation() {
    }

    public static List<Object> symbols(LspFeatures.Doc doc) {
        YamlNode root = parse(doc);
        if (root == null) {
            return List.of();
        }
        List<Object> result = new ArrayList<>();
        if (root instanceof YamlMap map) {
            for (YamlEntry entry : map.entries()) {
                result.add(symbol(entry.key(), entry.value(), entry.keySpan(), 0));
            }
        }
        // include/extends are file boundaries: never leak another file line number into this document.
        Pattern compose = Pattern.compile(
                "^\\s*(?:[A-Za-z0-9_.-]+\\s*:\\s*)?(!include\\s+|(?:-\\s+)?extends\\s*:\\s*)([\"']?)([^\"'\\s]+)");
        String[] lines = doc.text().split("\\n", -1);
        for (int i = 0; i < lines.length; i++) {
            Matcher matcher = compose.matcher(lines[i]);
            if (!matcher.find()) {
                continue;
            }
            String label = (matcher.group(1).contains("!include") ? "!include " : "extends ")
                    + matcher.group(3);
            Map<String, Object> symbol = new LinkedHashMap<>();
            symbol.put("name", label);
            symbol.put("kind", 2);
            symbol.put("detail", L10n.tr("外部文件", "External file"));
            symbol.put("range", range(i, matcher.start(3), i, matcher.end(3)));
            symbol.put("selectionRange", range(i, matcher.start(3), i, matcher.end(3)));
            result.add(symbol);
        }
        return result;
    }

    public static List<Object> foldingRanges(LspFeatures.Doc doc) {
        YamlNode root = parse(doc);
        List<Object> ranges = new ArrayList<>();
        if (root != null) {
            collectFolds(root, ranges);
        }
        collectCommentFolds(doc, ranges);
        return ranges;
    }

    private static void collectCommentFolds(LspFeatures.Doc doc, List<Object> ranges) {
        String[] lines = doc.text().split("\\n", -1);
        int start = -1;
        for (int i = 0; i <= lines.length; i++) {
            boolean comment = i < lines.length && lines[i].trim().startsWith("#");
            if (comment && start < 0) {
                start = i;
            } else if (!comment && start >= 0) {
                if (i - 1 > start) {
                    Map<String, Object> range = new LinkedHashMap<>();
                    range.put("startLine", start);
                    range.put("endLine", i - 1);
                    range.put("kind", "comment");
                    ranges.add(range);
                }
                start = -1;
            }
        }
    }

    public static List<Object> highlights(LspFeatures.Doc doc, int line, int character) {
        String token = tokenAt(doc, line, character);
        if (token == null) {
            return List.of();
        }
        List<Object> result = new ArrayList<>();
        Pattern pattern = Pattern.compile("(?<![A-Za-z0-9_./-])"
                + Pattern.quote(token) + "(?![A-Za-z0-9_./-])");
        String[] lines = doc.text().split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            Matcher matcher = pattern.matcher(lines[i]);
            while (matcher.find()) {
                Map<String, Object> highlight = new LinkedHashMap<>();
                highlight.put("range", range(i, matcher.start(), i, matcher.end()));
                highlight.put("kind", 1);
                result.add(highlight);
            }
        }
        return result;
    }

    public static List<Object> references(LspFeatures.Doc doc, int line, int character) {
        return references(doc, line, character, true);
    }

    public static List<Object> references(LspFeatures.Doc doc, int line, int character,
                                          boolean includeDeclaration) {
        String lineText = line >= 0 && line < doc.lines().size() ? doc.lines().get(line) : "";
        Object[] variable = LspFeatures.variableAt(lineText, character);
        if (variable != null) {
            return variableReferences(doc, String.valueOf(variable[0]), includeDeclaration);
        }
        String token = tokenAt(doc, line, character);
        if (token == null) {
            return List.of();
        }
        Path scripts = scriptsDir(doc.path());
        if (scripts == null) {
            return List.of();
        }
        Pattern pattern = Pattern.compile("(?<![A-Za-z0-9_./-])"
                + Pattern.quote(token) + "(?![A-Za-z0-9_./-])");
        List<Object> locations = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        if (includeDeclaration) {
            for (WorkspaceIndex.Declaration declaration : WorkspaceIndex.INSTANCE.declarations(token)) {
                addLocation(locations, seen, declaration.file(),
                        declaration.keySpan().startLine() - 1,
                        declaration.keySpan().startColumn() - 1,
                        declaration.keySpan().endColumn() - 1);
            }
        }
        List<Path> files = new ArrayList<>();
        try (var stream = Files.walk(scripts, 6)) {
            stream.filter(path -> path.toString().endsWith(".yaml")
                            || path.toString().endsWith(".yml"))
                    .limit(300)
                    .forEach(files::add);
        } catch (Exception ignored) {
            return locations;
        }
        for (Path file : files) {
            String text;
            try {
                text = Files.readString(file, StandardCharsets.UTF_8);
            } catch (Exception ignored) {
                continue;
            }
            String[] lines = text.split("\n", -1);
            for (int i = 0; i < lines.length; i++) {
                if (lines[i].trim().startsWith("#")) {
                    continue;
                }
                Matcher matcher = pattern.matcher(lines[i]);
                while (matcher.find()) {
                    addLocation(locations, seen, file, i, matcher.start(), matcher.end());
                }
            }
        }
        return locations;
    }

    private static List<Object> variableReferences(LspFeatures.Doc doc, String name,
                                                   boolean includeDeclaration) {
        Path scripts = scriptsDir(doc.path());
        List<Object> locations = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        if (scripts == null) {
            return locations;
        }
        Pattern placeholder = Pattern.compile(
                "\\$\\{" + Pattern.quote(name) + "(?::-([^}]*))?\\}"
                        + "|\\{\\{\\s*" + Pattern.quote(name) + "\\s*\\}\\}");
        Pattern declaration = Pattern.compile("^vars:\\s*$");
        Pattern key = Pattern.compile("^\\s{2}" + Pattern.quote(name) + ":\\s*");
        List<Path> files = new ArrayList<>();
        try (var stream = Files.walk(scripts, 6)) {
            stream.filter(path -> path.toString().endsWith(".yaml")
                            || path.toString().endsWith(".yml"))
                    .limit(300)
                    .forEach(files::add);
        } catch (Exception ignored) {
            return locations;
        }
        for (Path file : files) {
            String text;
            try {
                text = Files.readString(file, StandardCharsets.UTF_8);
            } catch (Exception ignored) {
                continue;
            }
            String[] lines = text.split("\n", -1);
            boolean inVars = false;
            for (int i = 0; i < lines.length; i++) {
                String current = lines[i];
                if (declaration.matcher(current).matches()) {
                    inVars = true;
                    continue;
                }
                if (inVars && !current.startsWith(" ") && !current.isBlank()) {
                    inVars = false;
                }
                if (includeDeclaration && inVars) {
                    Matcher keyMatcher = key.matcher(current);
                    if (keyMatcher.find()) {
                        addLocation(locations, seen, file, i, keyMatcher.start() + 2,
                                keyMatcher.start() + 2 + name.length());
                    }
                }
                if (current.trim().startsWith("#")) {
                    continue;
                }
                Matcher matcher = placeholder.matcher(current);
                while (matcher.find()) {
                    addLocation(locations, seen, file, i, matcher.start(), matcher.end());
                }
            }
        }
        return locations;
    }

    private static void addLocation(List<Object> locations, java.util.Set<String> seen,
                                    Path file, int line, int start, int end) {
        String key = file.toAbsolutePath().normalize() + "#" + line + ":" + start;
        if (!seen.add(key)) {
            return;
        }
        Map<String, Object> location = new LinkedHashMap<>();
        location.put("uri", file.toUri().toString());
        location.put("range", range(line, start, line, end));
        locations.add(location);
    }

    public static Object prepareRename(LspFeatures.Doc doc, int line, int character) {
        String lineText = line >= 0 && line < doc.lines().size() ? doc.lines().get(line) : "";
        Object[] variable = LspFeatures.variableAt(lineText, character);
        if (variable != null) {
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("range", range(line, (Integer) variable[1], line, (Integer) variable[2]));
            result.put("placeholder", String.valueOf(variable[0]));
            return result;
        }
        String token = tokenAt(doc, line, character);
        if (token == null || !NAMESPACED.matcher(token).matches()
                || token.startsWith("minecraft:")) {
            return null;
        }
        int start = LspFeatures.tokenStart(lineText, character);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("range", range(line, start, line, start + token.length()));
        result.put("placeholder", token);
        return result;
    }

    public static Object rename(LspFeatures.Doc doc, int line, int character, String newName) {
        String lineText = line >= 0 && line < doc.lines().size() ? doc.lines().get(line) : "";
        Object[] variable = LspFeatures.variableAt(lineText, character);
        if (variable != null) {
            if (newName == null || !newName.matches("[A-Za-z_][A-Za-z0-9_.-]*")) {
                return null;
            }
            return renameEdits(variableReferences(doc, String.valueOf(variable[0]), true), newName);
        }
        String token = tokenAt(doc, line, character);
        if (token == null || newName == null
                || !NAMESPACED.matcher(newName).matches()
                || token.startsWith("minecraft:")
                || token.startsWith("#") != newName.startsWith("#")) {
            return null;
        }
        if (!newName.equals(token)
                && !WorkspaceIndex.INSTANCE.declarations(newName).isEmpty()) {
            return null;
        }
        return renameEdits(references(doc, line, character), newName);
    }

    private static Object renameEdits(List<Object> refs, String newName) {
        if (refs.isEmpty()) {
            return null;
        }
        Map<String, List<Object>> changes = new LinkedHashMap<>();
        for (Object item : refs) {
            if (!(item instanceof Map<?, ?> location)
                    || !(location.get("uri") instanceof String uri)
                    || !(location.get("range") instanceof Map<?, ?> range)) {
                continue;
            }
            Map<String, Object> edit = new LinkedHashMap<>();
            edit.put("range", range);
            edit.put("newText", newName);
            changes.computeIfAbsent(uri, key -> new ArrayList<>()).add(edit);
        }
        if (changes.isEmpty()) {
            return null;
        }
        Map<String, Object> workspaceEdit = new LinkedHashMap<>();
        workspaceEdit.put("changes", changes);
        return workspaceEdit;
    }

    public static List<Object> whitespaceEdits(LspFeatures.Doc doc) {
        String text = doc.text();
        String[] lines = text.split("\\n", -1);
        String formatted = String.join("\n", formattedLines(doc));
        if (!formatted.endsWith("\n")) {
            formatted += "\n";
        }
        if (formatted.equals(text)) {
            return List.of();
        }
        Map<String, Object> edit = new LinkedHashMap<>();
        edit.put("range", range(0, 0, lines.length - 1,
                lines.length == 0 ? 0 : lines[lines.length - 1].length()));
        edit.put("newText", formatted);
        return List.of(edit);
    }

    /**
     * Format only the requested lines (LSP range formatting). Indentation is still
     * derived from the whole document, because the indent stack needs the lines above,
     * but only the requested block is rewritten - "format selection" keeps every other
     * line byte-identical.
     */
    public static List<Object> whitespaceEdits(LspFeatures.Doc doc, int startLine, int endLine) {
        String[] lines = doc.text().split("\\n", -1);
        int start = Math.max(0, startLine);
        int end = Math.min(lines.length - 1, endLine);
        if (start > end) {
            return List.of();
        }
        String[] formatted = formattedLines(doc);
        StringBuilder replacement = new StringBuilder();
        StringBuilder current = new StringBuilder();
        for (int i = start; i <= end; i++) {
            if (i > start) {
                replacement.append('\n');
                current.append('\n');
            }
            replacement.append(i < formatted.length ? formatted[i] : "");
            current.append(lines[i]);
        }
        if (replacement.toString().contentEquals(current)) {
            return List.of();
        }
        Map<String, Object> edit = new LinkedHashMap<>();
        edit.put("range", range(start, 0, end, lines[end].length()));
        edit.put("newText", replacement.toString());
        return List.of(edit);
    }

    /** The formatted document as lines, without adding or removing a final newline. */
    private static String[] formattedLines(LspFeatures.Doc doc) {
        String text = doc.text();
        String[] lines = text.split("\\n", -1);
        boolean valid;
        try {
            valid = YamlReader.read(new SourceFile(doc.path(), text)).diagnostics().isEmpty();
        } catch (Exception ignored) {
            valid = false;
        }
        String formatted = valid ? normalizeIndent(lines) : trimOnly(lines);
        return formatted.split("\n", -1);
    }

    /**
     * Re-indent the line under the cursor after the editor inserted a newline
     * (LSP on-type formatting). Only the leading whitespace is touched, and only while
     * the cursor still sits inside it - which is exactly where it lands after Enter.
     */
    public static List<Object> onTypeIndent(LspFeatures.Doc doc, int line, int character) {
        String[] lines = doc.text().split("\\n", -1);
        if (line <= 0 || line >= lines.length) {
            return List.of();
        }
        String current = lines[line];
        int indent = 0;
        while (indent < current.length() && current.charAt(indent) == ' ') {
            indent++;
        }
        int cursor = Math.max(0, Math.min(character, current.length()));
        if (cursor > indent || !current.substring(0, cursor).isBlank()) {
            return List.of();
        }
        int previous = line - 1;
        while (previous >= 0 && lines[previous].isBlank()) {
            previous--;
        }
        if (previous < 0) {
            return List.of();
        }
        String previousLine = stripTrailing(lines[previous]);
        int previousIndent = 0;
        while (previousIndent < previousLine.length()
                && previousLine.charAt(previousIndent) == ' ') {
            previousIndent++;
        }
        String previousContent = previousLine.substring(previousIndent);
        int desired = previousIndent;
        if (previousContent.endsWith(":")) {
            desired += 2;
        } else if (previousContent.startsWith("- ")) {
            // a sequence item keeps its own indent: "- " then the value
            desired += 2;
        }
        if (desired == indent) {
            return List.of();
        }
        Map<String, Object> edit = new LinkedHashMap<>();
        edit.put("range", range(line, 0, line, indent));
        edit.put("newText", " ".repeat(desired));
        return List.of(edit);
    }

    private static String trimOnly(String[] lines) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < lines.length; i++) {
            out.append(stripTrailing(lines[i]));
            if (i < lines.length - 1) {
                out.append('\n');
            }
        }
        return out.toString();
    }

    private static String normalizeIndent(String[] lines) {
        StringBuilder out = new StringBuilder();
        List<int[]> stack = new ArrayList<>();
        stack.add(new int[]{0, 0});
        boolean inBlock = false;
        int blockIndent = -1;
        int blockTargetIndent = 0;
        int flowDepth = 0;
        for (int i = 0; i < lines.length; i++) {
            String original = lines[i];
            if (original.isBlank()) {
                out.append("");
                if (i < lines.length - 1) {
                    out.append('\n');
                }
                continue;
            }
            int indent = 0;
            while (indent < original.length() && original.charAt(indent) == ' ') {
                indent++;
            }
            if (inBlock) {
                if (blockIndent < 0) {
                    blockIndent = indent;
                }
                if (indent >= blockIndent) {
                    String blockContent = original.substring(indent);
                    int extra = Math.max(0, indent - blockIndent);
                    out.append(" ".repeat(blockTargetIndent + 2 + extra)).append(blockContent);
                    if (i < lines.length - 1) {
                        out.append('\n');
                    }
                    continue;
                }
                inBlock = false;
            }
            String raw = stripTrailing(original);
            if (flowDepth > 0) {
                out.append(raw);
                flowDepth += bracketDelta(raw);
                if (i < lines.length - 1) {
                    out.append('\n');
                }
                continue;
            }
            String content = alignInlineComment(raw.substring(indent));
            while (stack.size() > 1 && indent < stack.get(stack.size() - 1)[0]) {
                stack.remove(stack.size() - 1);
            }
            int desired;
            if (indent == stack.get(stack.size() - 1)[0]) {
                desired = stack.get(stack.size() - 1)[1];
            } else {
                desired = stack.get(stack.size() - 1)[1] + 2;
                stack.add(new int[]{indent, desired});
            }
            out.append(" ".repeat(desired)).append(content);
            if (content.matches(".*:\\s*[|>][-+]?\\s*$")) {
                inBlock = true;
                blockIndent = -1;
                blockTargetIndent = desired;
            } else {
                flowDepth += bracketDelta(content);
            }
            if (i < lines.length - 1) {
                out.append('\n');
            }
        }
        return out.toString();
    }

    private static String alignInlineComment(String content) {
        int hash = -1;
        char quote = 0;
        for (int i = 0; i < content.length(); i++) {
            char c = content.charAt(i);
            if (quote != 0) {
                if (c == quote) {
                    quote = 0;
                }
                continue;
            }
            if (c == '"' || c == '\'') {
                quote = c;
            } else if (c == '#' && i > 0) {
                hash = i;
                break;
            }
        }
        if (hash <= 0) {
            return content;
        }
        int spaces = 0;
        for (int i = hash - 1; i >= 0 && content.charAt(i) == ' '; i--) {
            spaces++;
        }
        if (spaces == 1) {
            return content.substring(0, hash) + " " + content.substring(hash);
        }
        return content;
    }

    private static int bracketDelta(String line) {
        int depth = 0;
        char quote = 0;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (quote != 0) {
                if (c == quote) {
                    quote = 0;
                }
                continue;
            }
            if (c == '"' || c == '\'') {
                quote = c;
            } else if (c == '[' || c == '{') {
                depth++;
            } else if (c == ']' || c == '}') {
                depth--;
            }
        }
        return depth;
    }

    private static String stripTrailing(String line) {
        int end = line.length();
        while (end > 0 && (line.charAt(end - 1) == ' ' || line.charAt(end - 1) == '\t')) {
            end--;
        }
        return line.substring(0, end);
    }

    public static Map<String, Object> semanticTokens(LspFeatures.Doc doc) {
        return Map.of("data", encodeTokens(sortedTokens(doc), -1, -1));
    }

    /**
     * The same tokens restricted to a line range (LSP semanticTokens/range). The editor
     * asks for this while scrolling, so it has to be a real subset instead of the whole
     * document re-sent.
     */
    public static Map<String, Object> semanticTokens(LspFeatures.Doc doc, int startLine, int endLine) {
        return Map.of("data", encodeTokens(sortedTokens(doc), startLine, endLine));
    }

    private static List<int[]> sortedTokens(LspFeatures.Doc doc) {
        YamlNode root = parse(doc);
        List<int[]> tokens = new ArrayList<>();
        if (root != null) {
            collectTokens(root, "", tokens);
        }
        tokens.sort((a, b) -> a[0] != b[0] ? Integer.compare(a[0], b[0])
                : Integer.compare(a[1], b[1]));
        return tokens;
    }

    private static List<Integer> encodeTokens(List<int[]> tokens, int startLine, int endLine) {
        List<Integer> data = new ArrayList<>();
        int previousLine = 0;
        int previousStart = 0;
        int previousEnd = -1;
        for (int[] token : tokens) {
            if (startLine >= 0 && (token[0] < startLine || token[0] > endLine)) {
                continue;
            }
            if (token[0] == previousLine && token[1] < previousEnd) {
                continue;
            }
            previousEnd = token[1] + token[2];
            int deltaLine = token[0] - previousLine;
            int deltaStart = deltaLine == 0 ? token[1] - previousStart : token[1];
            data.add(deltaLine);
            data.add(deltaStart);
            data.add(token[2]);
            data.add(token[3]);
            data.add(0);
            previousLine = token[0];
            previousStart = token[1];
        }
        return data;
    }

    private static void collectTokens(YamlNode node, String parentKey, List<int[]> tokens) {
        if (node instanceof YamlMap map) {
            for (YamlEntry entry : map.entries()) {
                addToken(tokens, entry.keySpan(),
                        NAMESPACED.matcher(entry.key()).matches() ? 0 : 1);
                collectTokens(entry.value(), entry.key(), tokens);
            }
            return;
        }
        if (node instanceof YamlSeq seq) {
            for (YamlNode item : seq.items()) {
                collectTokens(item, parentKey, tokens);
            }
            return;
        }
        if (!(node instanceof YamlScalar scalar)) {
            return;
        }
        if ("type".equals(parentKey) && scalar.value() instanceof String) {
            addToken(tokens, scalar.span(), 3);
        } else if (scalar.value() instanceof String text
                && NAMESPACED.matcher(text).matches()) {
            addToken(tokens, scalar.span(), 0);
        } else if (scalar.value() instanceof Number) {
            addToken(tokens, scalar.span(), 2);
        }
    }

    private static void addToken(List<int[]> tokens, SourceSpan span, int type) {
        int line = span.startLine() - 1;
        int start = span.startColumn() - 1;
        int width = span.endColumn() - span.startColumn();
        if (line < 0 || start < 0 || width <= 0 || span.endLine() != span.startLine()) {
            return;
        }
        tokens.add(new int[]{line, start, width, type});
    }
    public static List<Object> codeLenses(LspFeatures.Doc doc) {
        YamlNode root = parse(doc);
        List<Object> lenses = new ArrayList<>();
        if (!(root instanceof YamlMap map)) {
            return lenses;
        }
        YamlNode recipesNode = map.entry("recipes").map(YamlEntry::value).orElse(null);
        if (recipesNode instanceof YamlMap recipes) {
            for (YamlEntry entry : recipes.entries()) {
                addLens(lenses, entry.keySpan(), L10n.tr("查看配方 JSON", "View recipe JSON"),
                        "uniyaml.showRecipeJson", entry.key());
                addLens(lenses, entry.keySpan(), L10n.tr("安全修改…", "Safe edit…"), "uniyaml.safeModify",
                        List.of());
            }
        }
        for (String directive : List.of("items", "blocks", "advancement", "loot")) {
            YamlNode node = map.entry(directive).map(YamlEntry::value).orElse(null);
            if (node instanceof YamlMap entries) {
                for (YamlEntry entry : entries.entries()) {
                    if (entry.key().equals("modify") && entry.value() instanceof YamlMap targets) {
                        for (YamlEntry target : targets.entries()) {
                            addLens(lenses, target.keySpan(), L10n.tr("复制目标表 id", "Copy table id"),
                                    "uniyaml.copyId", target.key());
                        }
                    } else {
                        addLens(lenses, entry.keySpan(), L10n.tr("复制 id", "Copy id"),
                                "uniyaml.copyId", entry.key());
                    }
                }
            }
        }
        YamlNode tagsNode = map.entry("tags").map(YamlEntry::value).orElse(null);
        if (tagsNode instanceof YamlMap kinds) {
            for (YamlEntry kind : kinds.entries()) {
                if (kind.value() instanceof YamlMap tags) {
                    for (YamlEntry tag : tags.entries()) {
                        addLens(lenses, tag.keySpan(), L10n.tr("复制 #tag", "Copy #tag"),
                                "uniyaml.copyId", "#" + tag.key());
                    }
                }
            }
        }
        return lenses;
    }
    private static void addLens(List<Object> lenses, SourceSpan span, String title,
                               String commandId, String argument) {
        addLens(lenses, span, title, commandId, List.of(argument));
    }

    private static void addLens(List<Object> lenses, SourceSpan span, String title,
                                String commandId, List<Object> arguments) {
        Map<String, Object> lens = new LinkedHashMap<>();
        lens.put("range", range(span));
        Map<String, Object> command = new LinkedHashMap<>();
        command.put("title", title);
        command.put("command", commandId);
        command.put("arguments", arguments);
        lens.put("command", command);
        lenses.add(lens);
    }

    public static List<Object> selectionRanges(LspFeatures.Doc doc, List<int[]> positions) {
        String[] lines = doc.text().split("\\n", -1);
        List<Object> result = new ArrayList<>();
        int lastLine = Math.max(0, lines.length - 1);
        int lastChar = lines.length == 0 ? 0 : lines[lastLine].length();
        for (int[] position : positions) {
            int line = Math.max(0, Math.min(position[0], lastLine));
            int character = Math.max(0, Math.min(position[1], lines[line].length()));
            Map<String, Object> documentRange = range(0, 0, lastLine, lastChar);
            int indent = 0;
            while (indent < lines[line].length() && lines[line].charAt(indent) == ' ') {
                indent++;
            }
            int blockStart = line;
            while (blockStart > 0) {
                String previous = lines[blockStart - 1];
                if (previous.isBlank()) {
                    break;
                }
                int previousIndent = 0;
                while (previousIndent < previous.length()
                        && previous.charAt(previousIndent) == ' ') {
                    previousIndent++;
                }
                if (previousIndent < indent) {
                    break;
                }
                blockStart--;
            }
            int blockEnd = line;
            while (blockEnd + 1 < lines.length) {
                String next = lines[blockEnd + 1];
                if (next.isBlank()) {
                    break;
                }
                int nextIndent = 0;
                while (nextIndent < next.length() && next.charAt(nextIndent) == ' ') {
                    nextIndent++;
                }
                if (nextIndent < indent) {
                    break;
                }
                blockEnd++;
            }
            Map<String, Object> blockRange = range(blockStart, 0, blockEnd,
                    lines[blockEnd].length());
            Map<String, Object> lineRange = range(line, 0, line, lines[line].length());
            int tokenStart = character;
            while (tokenStart > 0 && isTokenChar(lines[line].charAt(tokenStart - 1))) {
                tokenStart--;
            }
            int tokenEnd = character;
            while (tokenEnd < lines[line].length() && isTokenChar(lines[line].charAt(tokenEnd))) {
                tokenEnd++;
            }
            Map<String, Object> wordRange = range(line, tokenStart, line, tokenEnd);

            Map<String, Object> current = documentRange;
            if (!sameRange(blockRange, documentRange)) {
                current = Map.of("range", blockRange, "parent", current);
            }
            current = Map.of("range", lineRange, "parent", current);
            if (tokenEnd > tokenStart) {
                current = Map.of("range", wordRange, "parent", current);
            }
            result.add(current);
        }
        return result;
    }

    private static boolean isTokenChar(char c) {
        return Character.isLetterOrDigit(c) || c == '_' || c == ':' || c == '.'
                || c == '/' || c == '#' || c == '-';
    }

    private static boolean sameRange(Map<String, Object> a, Map<String, Object> b) {
        return String.valueOf(a).equals(String.valueOf(b));
    }
    public static List<Object> itemIcons(LspFeatures.Doc doc, Path root) {
        List<Object> icons = new ArrayList<>();
        if (root == null || doc == null) {
            return icons;
        }
        String text = doc.text();
        Pattern pattern = Pattern.compile("\\b([a-z0-9_.-]+):([a-z0-9_./-]+)\\b");
        Matcher matcher = pattern.matcher(text);
        while (matcher.find() && icons.size() < 500) {
            String id = matcher.group();
            boolean item = com.uniyaml.core.registry.RegistrySnapshot.INSTANCE.hasItem(id);
            boolean block = com.uniyaml.core.registry.RegistrySnapshot.INSTANCE.hasBlock(id);
            if (!item && !block) {
                continue;
            }
            String namespace = matcher.group(1);
            String resource = matcher.group(2);
            Path icon = root.resolve("config/uniyaml/icons")
                    .resolve(namespace).resolve("item").resolve(resource + ".png");
            if (!Files.isRegularFile(icon)) {
                icon = root.resolve("config/uniyaml/icons")
                        .resolve(namespace).resolve("block").resolve(resource + ".png");
            }
            if (!Files.isRegularFile(icon)) {
                continue;
            }
            int line = text.substring(0, matcher.start()).split("\\n", -1).length - 1;
            int lineStart = text.lastIndexOf('\n', matcher.start() - 1) + 1;
            String prefix = text.substring(lineStart, matcher.start());
            if (prefix.trim().startsWith("#")) {
                continue;
            }
            int character = matcher.start() - lineStart;
            Map<String, Object> range = new LinkedHashMap<>();
            range.put("start", Map.of("line", line, "character", character));
            range.put("end", Map.of("line", line, "character", character + id.length()));
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("range", range);
            entry.put("id", id);
            entry.put("icon", icon.toUri().toString());
            entry.put("kind", item ? "item" : "block");
            icons.add(entry);
        }
        return icons;
    }
    public static List<Object> expandedSymbols(LspFeatures.Doc doc) {
        List<Object> symbols = new ArrayList<>();
        Set<Path> visited = new java.util.LinkedHashSet<>();
        collectExpanded(doc.path(), doc.text(), visited, symbols);
        return symbols;
    }

    private static void collectExpanded(Path file, String text, Set<Path> visited,
                                        List<Object> symbols) {
        Path normalized = file == null ? Path.of(".") : file.toAbsolutePath().normalize();
        if (!visited.add(normalized)) {
            return;
        }
        YamlNode root = parse(file, text);
        if (root instanceof YamlMap map) {
            for (YamlEntry entry : map.entries()) {
                if (entry.value() instanceof YamlMap children
                        && List.of("recipes", "items", "blocks", "advancement", "loot")
                        .contains(entry.key())) {
                    for (YamlEntry child : children.entries()) {
                        if (!child.key().equals("modify")) {
                            symbols.add(info(child.key(), 19, file, child.keySpan()));
                        }
                    }
                } else if ("tags".equals(entry.key())
                        && entry.value() instanceof YamlMap kinds) {
                    for (YamlEntry kind : kinds.entries()) {
                        if (kind.value() instanceof YamlMap tags) {
                            for (YamlEntry tag : tags.entries()) {
                                symbols.add(info("#" + tag.key(), 19, file, tag.keySpan()));
                            }
                        }
                    }
                }
            }
        }
        String[] lines = text.split("\\n", -1);
        Pattern compose = Pattern.compile(
                "^\\s*(?:[A-Za-z0-9_.-]+\\s*:\\s*)?(!include\\s+|(?:-\\s+)?extends\\s*:\\s*)([\"']?)([^\"'\\s]+)");
        for (int i = 0; i < lines.length; i++) {
            Matcher matcher = compose.matcher(lines[i]);
            if (!matcher.find()) {
                continue;
            }
            String target = matcher.group(3);
            Path resolved = LspFeatures.resolveCompositionPath(file, target);
            if (resolved == null) {
                continue;
            }
            Map<String, Object> location = new LinkedHashMap<>();
            location.put("uri", resolved.toUri().toString());
            location.put("range", range(0, 0, 0, 0));
            Map<String, Object> symbol = new LinkedHashMap<>();
            symbol.put("name", "include: " + target);
            symbol.put("kind", 2);
            symbol.put("location", location);
            symbols.add(symbol);
            try {
                collectExpanded(resolved, Files.readString(resolved, StandardCharsets.UTF_8),
                        visited, symbols);
            } catch (Exception ignored) {
            }
        }
    }

    private static Map<String, Object> info(String name, int kind, Path file, SourceSpan span) {
        Map<String, Object> location = new LinkedHashMap<>();
        location.put("uri", file.toUri().toString());
        location.put("range", range(span));
        Map<String, Object> symbol = new LinkedHashMap<>();
        symbol.put("name", name);
        symbol.put("kind", kind);
        symbol.put("location", location);
        return symbol;
    }
    /** A short form of an evaluated call result for the inlay hint. */
    private static String describeValue(Object value) {
        if (value instanceof String text) {
            String oneLine = text.replace('\n', ' ').trim();
            return " = " + (oneLine.length() > 24 ? oneLine.substring(0, 24) + "…" : oneLine);
        }
        if (value instanceof Integer || value instanceof Boolean) {
            return " = " + value;
        }
        if (value instanceof List<?> layers) {
            if (layers.isEmpty()) {
                return " → 0";
            }
            String[] firstRows = String.valueOf(layers.get(0)).split("\n", -1);
            int width = 0;
            int cells = 0;
            for (Object layer : layers) {
                for (String row : String.valueOf(layer).split("\n", -1)) {
                    width = Math.max(width, row.length());
                    cells += row.length();
                }
            }
            return " → " + width + "x" + layers.size() + "x" + firstRows.length
                    + " · " + cells + L10n.tr(" 格", " cells");
        }
        return "";
    }

    public static List<Object> inlayHints(LspFeatures.Doc doc) {
        Map<String, Object> variables = LspFeatures.declaredVariables(doc);
        Pattern pattern = Pattern.compile(
                "\\$\\{([A-Za-z_][A-Za-z0-9_.-]*)(?::-([^}]*))?\\}"
                        + "|\\{\\{\\s*([A-Za-z_][A-Za-z0-9_.-]*)"
                        + "(?:\\s*\\|\\s*default\\([^)]*\\))?\\s*\\}\\}");
        List<Object> hints = new ArrayList<>();
        String[] lines = doc.text().split("\\n", -1);
        Pattern includePath = Pattern.compile(
                "^\\s*(?:[A-Za-z0-9_.-]+\\s*:\\s*)?(!include\\s+|(?:-\\s+)?extends\\s*:\\s*)([\"']?)([^\"'\\s]+)");
        for (int i = 0; i < lines.length; i++) {
            Matcher include = includePath.matcher(lines[i]);
            if (include.find()) {
                String target = include.group(3);
                Path resolved = LspFeatures.resolveCompositionPath(doc.path(), target);
                Map<String, Object> position = new LinkedHashMap<>();
                position.put("line", i);
                position.put("character", include.end(3));
                Map<String, Object> hint = new LinkedHashMap<>();
                hint.put("position", position);
                hint.put("label", resolved == null ? L10n.tr(" → 缺失", " → missing") : " → " + resolved.getFileName());
                hint.put("kind", 2);
                hint.put("paddingLeft", true);
                hints.add(hint);
            }
            Matcher matcher = pattern.matcher(lines[i]);
            while (matcher.find()) {
                String name = matcher.group(1) != null ? matcher.group(1) : matcher.group(3);
                Object value = variables.get(name);
                if (value == null || String.valueOf(value).startsWith("<")) {
                    continue;
                }
                Map<String, Object> position = new LinkedHashMap<>();
                position.put("line", i);
                position.put("character", matcher.end());
                Map<String, Object> hint = new LinkedHashMap<>();
                hint.put("position", position);
                hint.put("label", " = " + value);
                hint.put("kind", 2);
                hint.put("paddingLeft", true);
                hints.add(hint);
            }
            // Compile-time calls: show what they evaluate to, so a shape is visible while typing.
            Matcher call = FUNCTION_CALL.matcher(lines[i]);
            while (call.find()) {
                Object value = com.uniyaml.core.function.CallEvaluator.evaluateWhole(
                        "${" + call.group(1) + "}", variables,
                        SourceSpan.point(doc.path(), i + 1, 1), new ArrayList<>());
                if (value == null) {
                    continue;
                }
                Map<String, Object> position = new LinkedHashMap<>();
                position.put("line", i);
                position.put("character", call.end());
                Map<String, Object> hint = new LinkedHashMap<>();
                hint.put("position", position);
                hint.put("label", describeValue(value));
                hint.put("kind", 2);
                hint.put("paddingLeft", true);
                hints.add(hint);
            }
        }
        return hints;
    }

    public static List<Object> documentLinks(LspFeatures.Doc doc) {
        List<Object> links = new ArrayList<>();
        String[] lines = doc.text().split("\\n", -1);
        for (int i = 0; i < lines.length; i++) {
            Matcher matcher = COMPOSITION_REF.matcher(lines[i]);
            if (!matcher.find()) {
                continue;
            }
            Path resolved = LspFeatures.resolveCompositionPath(doc.path(), matcher.group(3));
            if (resolved == null) {
                continue;
            }
            Map<String, Object> link = new LinkedHashMap<>();
            link.put("range", range(i, matcher.start(2), i, matcher.end(2)));
            link.put("target", resolved.toUri().toString());
            link.put("tooltip", resolved.toString());
            links.add(link);
        }
        return links;
    }

    /**
     * Edits that keep `!include` / `extends` references working after a script file is
     * renamed (LSP workspace/willRenameFiles). Returns null when no other script refers
     * to the old path, which the server answers with "no edits".
     */
    public static Object renameFileEdits(Path oldPath, Path newPath, Path scriptsDir) {
        if (oldPath == null || newPath == null || scriptsDir == null
                || !Files.isDirectory(scriptsDir)) {
            return null;
        }
        Path target = oldPath.toAbsolutePath().normalize();
        List<Path> files = new ArrayList<>();
        try (var stream = Files.walk(scriptsDir, 6)) {
            stream.filter(path -> path.toString().endsWith(".yaml")
                            || path.toString().endsWith(".yml"))
                    .forEach(files::add);
        } catch (Exception ignored) {
            return null;
        }
        Map<String, Object> changes = new LinkedHashMap<>();
        for (Path file : files) {
            if (file.toAbsolutePath().normalize().equals(target)) {
                continue;
            }
            String text;
            try {
                text = Files.readString(file, StandardCharsets.UTF_8);
            } catch (Exception ignored) {
                continue;
            }
            String[] lines = text.split("\\n", -1);
            List<Object> edits = new ArrayList<>();
            for (int i = 0; i < lines.length; i++) {
                Matcher matcher = COMPOSITION_REF.matcher(lines[i]);
                if (!matcher.find()) {
                    continue;
                }
                Path resolved = LspFeatures.resolveCompositionPath(file, matcher.group(3));
                if (resolved == null || !resolved.toAbsolutePath().normalize().equals(target)) {
                    continue;
                }
                Map<String, Object> edit = new LinkedHashMap<>();
                edit.put("range", range(i, matcher.start(3), i, matcher.end(3)));
                edit.put("newText", relativeReference(file, matcher.group(3), newPath));
                edits.add(edit);
            }
            if (!edits.isEmpty()) {
                changes.put(file.toUri().toString(), edits);
            }
        }
        if (changes.isEmpty()) {
            return null;
        }
        Map<String, Object> workspaceEdit = new LinkedHashMap<>();
        workspaceEdit.put("changes", changes);
        return workspaceEdit;
    }

    /** The reference text to write in `file` so it points at `newPath`. */
    private static String relativeReference(Path file, String original, Path newPath) {
        Path parent = file.getParent();
        if (parent == null) {
            return newPath.getFileName().toString();
        }
        String relative = parent.relativize(newPath.toAbsolutePath().normalize())
                .toString().replace('\\', '/');
        if (!original.contains(".")) {
            // the reference left the extension out and relied on the .yaml/.yml fallback
            for (String suffix : List.of(".yaml", ".yml")) {
                if (relative.endsWith(suffix)) {
                    return relative.substring(0, relative.length() - suffix.length());
                }
            }
        }
        return relative;
    }

    public static List<Object> workspaceSymbols(Path scripts, String query) {
        String lower = query == null ? "" : query.toLowerCase(java.util.Locale.ROOT);
        if (!WorkspaceIndex.INSTANCE.all().isEmpty()) {
            List<WorkspaceIndex.Declaration> found = new ArrayList<>();
            for (var entry : WorkspaceIndex.INSTANCE.all().entrySet()) {
                if (matches(entry.getKey(), lower)) {
                    found.addAll(entry.getValue());
                }
            }
            found.sort(java.util.Comparator
                    .comparingInt((WorkspaceIndex.Declaration declaration) ->
                            symbolScore(declaration.id(), lower))
                    .thenComparingInt(declaration -> declaration.id().length())
                    .thenComparing(WorkspaceIndex.Declaration::id));
            List<Object> indexed = new ArrayList<>();
            for (WorkspaceIndex.Declaration declaration : found) {
                indexed.add(symbol(declaration.id(), declaration.file(),
                        declaration.keySpan(), declaration.kind()));
                if (indexed.size() >= 300) {
                    break;
                }
            }
            return indexed;
        }
        if (scripts == null || !Files.isDirectory(scripts)) {
            return List.of();
        }
        List<Object> results = new ArrayList<>();
        List<Path> files = new ArrayList<>();
        try (var stream = Files.walk(scripts, 6)) {
            stream.filter(path -> path.toString().endsWith(".yaml")
                            || path.toString().endsWith(".yml"))
                    .limit(500)
                    .forEach(files::add);
        } catch (Exception ignored) {
            return List.of();
        }
        for (Path file : files) {
            String text;
            try {
                text = Files.readString(file, StandardCharsets.UTF_8);
            } catch (Exception ignored) {
                continue;
            }
            YamlNode root = parse(file, text);
            if (!(root instanceof YamlMap map)) {
                continue;
            }
            for (YamlEntry entry : map.entries()) {
                if (entry.value() instanceof YamlMap children) {
                    for (YamlEntry child : children.entries()) {
                        if (matches(child.key(), lower)) {
                            results.add(symbol(child.key(), file, child.keySpan(), "unknown"));
                        }
                        if (results.size() >= 300) {
                            return results;
                        }
                    }
                } else if (matches(entry.key(), lower)) {
                    results.add(symbol(entry.key(), file, entry.keySpan(), "unknown"));
                }
            }
        }
        return results;
    }

    private static int symbolScore(String name, String query) {
        if (query.isEmpty() || name.equalsIgnoreCase(query)) {
            return 0;
        }
        String lower = name.toLowerCase(java.util.Locale.ROOT);
        return lower.startsWith(query) ? 1 : lower.contains(query) ? 2 : 3;
    }

    private static boolean matches(String name, String query) {
        return query.isEmpty() || name.toLowerCase(java.util.Locale.ROOT).contains(query);
    }

    private static Map<String, Object> symbol(String name, Path file, SourceSpan span, String kind) {
        Map<String, Object> location = new LinkedHashMap<>();
        location.put("uri", file.toUri().toString());
        location.put("range", range(span));
        Map<String, Object> symbol = new LinkedHashMap<>();
        symbol.put("name", name);
        symbol.put("kind", 19);
        symbol.put("location", location);
        return symbol;
    }


    private static YamlNode parse(Path file, String text) {
        try {
            return YamlReader.read(new SourceFile(file, text)).root();
        } catch (Exception e) {
            return null;
        }
    }

    private static YamlNode parse(LspFeatures.Doc doc) {
        try {
            return YamlReader.read(new SourceFile(doc.path(), doc.text())).root();
        } catch (Exception e) {
            return null;
        }
    }

    private static Map<String, Object> symbol(String name, YamlNode value,
                                              SourceSpan keySpan, int depth) {
        Map<String, Object> symbol = new LinkedHashMap<>();
        symbol.put("name", name);
        symbol.put("kind", depth == 0 ? 3 : (value instanceof YamlMap ? 19 : 7));
        symbol.put("range", range(value.span()));
        symbol.put("selectionRange", range(keySpan));
        List<Object> children = new ArrayList<>();
        if (depth < 3) {
            if (value instanceof YamlMap map) {
                for (YamlEntry entry : map.entries()) {
                    if (children.size() >= 80) {
                        break;
                    }
                    children.add(symbol(entry.key(), entry.value(), entry.keySpan(), depth + 1));
                }
            } else if (value instanceof YamlSeq seq) {
                int index = 0;
                for (YamlNode item : seq.items()) {
                    if (children.size() >= 40) {
                        break;
                    }
                    children.add(symbol("[" + index++ + "]", item, item.span(), depth + 1));
                }
            }
        }
        if (!children.isEmpty()) {
            symbol.put("children", children);
        }
        return symbol;
    }

    private static void collectFolds(YamlNode node, List<Object> ranges) {
        SourceSpan span = node.span();
        if (span.endLine() > span.startLine()) {
            Map<String, Object> range = new LinkedHashMap<>();
            range.put("startLine", span.startLine() - 1);
            range.put("endLine", span.endLine() - 1);
            range.put("kind", "region");
            ranges.add(range);
        }
        if (node instanceof YamlMap map) {
            for (YamlEntry entry : map.entries()) {
                collectFolds(entry.value(), ranges);
            }
        } else if (node instanceof YamlSeq seq) {
            for (YamlNode item : seq.items()) {
                collectFolds(item, ranges);
            }
        }
    }

    private static String tokenAt(LspFeatures.Doc doc, int line, int character) {
        String[] lines = doc.text().split("\n", -1);
        if (line < 0 || line >= lines.length) {
            return null;
        }
        String text = lines[line];
        Matcher namespaced = NAMESPACED.matcher(text);
        while (namespaced.find()) {
            if (character >= namespaced.start() && character <= namespaced.end()) {
                return namespaced.group();
            }
        }
        Matcher key = KEY.matcher(text);
        while (key.find()) {
            if (character >= key.start() && character <= key.end()) {
                return key.group();
            }
        }
        return null;
    }

    private static Path scriptsDir(Path path) {
        Path current = path == null ? null : path.getParent();
        while (current != null) {
            String name = current.getFileName() == null ? "" : current.getFileName().toString();
            if (name.equals("scripts")) {
                return current;
            }
            current = current.getParent();
        }
        return null;
    }

    private static Map<String, Object> range(SourceSpan span) {
        return range(span.startLine() - 1, span.startColumn() - 1,
                Math.max(span.endLine() - 1, span.startLine() - 1),
                Math.max(span.endColumn() - 1, 0));
    }

    private static Map<String, Object> range(int startLine, int startColumn,
                                             int endLine, int endColumn) {
        Map<String, Object> start = new LinkedHashMap<>();
        start.put("line", Math.max(0, startLine));
        start.put("character", Math.max(0, startColumn));
        Map<String, Object> end = new LinkedHashMap<>();
        end.put("line", Math.max(0, endLine));
        end.put("character", Math.max(0, endColumn));
        Map<String, Object> range = new LinkedHashMap<>();
        range.put("start", start);
        range.put("end", end);
        return range;
    }
}
