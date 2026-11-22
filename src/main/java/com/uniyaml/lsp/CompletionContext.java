package com.uniyaml.lsp;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.uniyaml.core.SourceFile;
import com.uniyaml.core.SourceSpan;
import com.uniyaml.core.YamlEntry;
import com.uniyaml.core.YamlMap;
import com.uniyaml.core.YamlNode;
import com.uniyaml.core.YamlReader;
import com.uniyaml.core.YamlScalar;
import com.uniyaml.core.YamlSeq;

/** Resolves the completion context (directive, key path, slot) from the AST or indentation. */
public final class CompletionContext {

    public enum Slot {
        KEY,
        VALUE,
        SEQ_ITEM,
        UNKNOWN
    }

/** Resolves the completion context (directive, key path, slot) from the AST or indentation. */
    public record Ctx(List<String> path, Slot slot, String key, String directive,
                      boolean flow, boolean parsed) {

        public boolean in(String directiveName) {
            return directiveName.equals(directive);
        }

        public String parentKey() {
            return path.size() >= 2 ? path.get(path.size() - 2) : "";
        }
    }

    private static final CompletionContext EMPTY =
            new CompletionContext();

    private CompletionContext() {
    }

    private static String lastText;
    private static YamlNode lastRoot;

    public static Ctx resolve(LspFeatures.Doc doc, int line, int character) {
        List<String> lines = doc.lines();
        String current = line < lines.size() ? lines.get(line) : "";
        boolean flow = current.contains("{") || current.contains("[");
        String lineKey = keyOnLine(current, character);

        YamlNode root = parse(doc);
        if (root instanceof YamlMap map) {
            List<String> path = new ArrayList<>();
            Slot slot = walk(map, line + 1, character + 1, path, false);
            if (slot != Slot.UNKNOWN) {
                String key = slot == Slot.VALUE ? path.get(path.size() - 1) : lineKey;
                String directive = path.isEmpty() ? "" : path.get(0);
                return new Ctx(List.copyOf(path), slot, key, directive, flow, true);
            }
        }

        List<String> fallbackPath = new ArrayList<>(indentPath(lines, line, lineKey));
        if (flow && !lineKey.isEmpty()) {
            String outer = keyBeforeFlow(current, character);
            if (!outer.isEmpty() && !outer.equals(lineKey)) {
                fallbackPath.add(Math.max(0, fallbackPath.size() - 1), outer);
            }
        }
        Slot fallbackSlot = lineKey.isEmpty() ? Slot.KEY : Slot.VALUE;
        String fallbackDirective = fallbackPath.isEmpty() ? "" : fallbackPath.get(0);
        return new Ctx(List.copyOf(fallbackPath), fallbackSlot, lineKey, fallbackDirective, flow,
                false);
    }

    private static List<String> indentPath(List<String> lines, int line, String currentKey) {
        List<String> path = new ArrayList<>();
        int currentIndent = indent(lines, line);
        for (int i = line - 1; i >= 0 && currentIndent > 0; i--) {
            String text = lines.get(i);
            String trimmed = text.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue;
            }
            int lineIndent = indent(lines, i);
            if (lineIndent >= currentIndent) {
                continue;
            }
            boolean seqItem = trimmed.startsWith("- ");
            String body = seqItem ? trimmed.substring(2).trim() : trimmed;
            String key;
            if (body.endsWith(":")) {
                key = body.substring(0, body.length() - 1).trim();
            } else {
                int colon = body.indexOf(": ");
                if (colon <= 0) {
                    continue;
                }
                key = body.substring(0, colon).trim();
            }
            if (key.isEmpty()) {
                continue;
            }
            int keyIndent = seqItem ? lineIndent + 2 : lineIndent;
            if (currentIndent > keyIndent) {
                path.add(0, key);
            }
            if (seqItem) {
                path.add(0, "*");
            }
            currentIndent = lineIndent;
        }
        if (!currentKey.isEmpty()) {
            path.add(currentKey);
        }
        return path;
    }

    private static String keyBeforeFlow(String line, int character) {
        String text = line.substring(0, Math.min(character, line.length()));
        int open = text.indexOf('{');
        if (open < 0) {
            open = text.indexOf('[');
        }
        if (open <= 0) {
            return "";
        }
        return keyOnLine(text.substring(0, open), open);
    }

    private static int indent(List<String> lines, int line) {
        if (line < 0 || line >= lines.size()) {
            return 0;
        }
        String text = lines.get(line);
        int count = 0;
        while (count < text.length() && text.charAt(count) == ' ') {
            count++;
        }
        return count;
    }

    private static YamlNode parse(LspFeatures.Doc doc) {
        if (doc.text().equals(lastText)) {
            return lastRoot;
        }
        lastText = doc.text();
        lastRoot = null;
        try {
            var read = YamlReader.read(new SourceFile(doc.path(), doc.text()));
            lastRoot = read.root();
        } catch (Exception ignored) {
            lastRoot = null;
        }
        return lastRoot;
    }

    private static Slot walk(YamlNode node, int line, int column, List<String> path, boolean inSeq) {
        SourceSpan span = node.span();
        if (!contains(span, line, column)) {
            return Slot.UNKNOWN;
        }
        if (node instanceof YamlMap map) {
            for (YamlEntry entry : map.entries()) {
                if (contains(entry.keySpan(), line, column)) {
                    path.add(entry.key());
                    return Slot.KEY;
                }
                if (contains(entry.value().span(), line, column)) {
                    path.add(entry.key());
                    Slot inner = walk(entry.value(), line, column, path, false);
                    if (inner != Slot.UNKNOWN) {
                        return inner;
                    }
                    return Slot.VALUE;
                }
            }
            return Slot.KEY;
        }
        if (node instanceof YamlSeq seq) {
            for (YamlNode item : seq.items()) {
                if (contains(item.span(), line, column)) {
                    path.add("*");
                    Slot inner = walk(item, line, column, path, true);
                    return inner == Slot.UNKNOWN ? Slot.SEQ_ITEM : inner;
                }
            }
            return Slot.SEQ_ITEM;
        }
        if (node instanceof YamlScalar) {
            return Slot.VALUE;
        }
        return Slot.UNKNOWN;
    }

    private static boolean contains(SourceSpan span, int line, int column) {
        if (line < span.startLine() || line > span.endLine()) {
            return false;
        }
        if (line == span.startLine() && column < span.startColumn()) {
            return false;
        }
        return line != span.endLine() || column <= span.endColumn();
    }

    private static String keyOnLine(String line, int character) {
        int limit = Math.min(character, line.length());
        String text = line.substring(0, limit);
        int open = text.lastIndexOf('{');
        if (open >= 0) {
            int close = line.indexOf('}', open);
            boolean inside = close < 0 || limit <= close;
            if (inside) {
                text = text.substring(open + 1);
            }
        }
        text = text.trim();
        if (text.startsWith("- ")) {
            text = text.substring(2).trim();
        }
        if (text.isEmpty()) {
            return "";
        }
        if (text.endsWith(":")) {
            String candidate = text.substring(0, text.length() - 1).trim();
            int space = candidate.indexOf(": ");
            if (space > 0) {
                candidate = candidate.substring(0, space);
            }
            return candidate;
        }
        int idx = text.indexOf(": ");
        return idx > 0 ? text.substring(0, idx).trim() : "";
    }
    private static String directiveOf(LspFeatures.Doc doc, List<String> lines, int line) {
        for (int i = Math.min(line, lines.size() - 1); i >= 0; i--) {
            String text = lines.get(i);
            if (text.isEmpty() || text.startsWith("#")) {
                continue;
            }
            if (!Character.isWhitespace(text.charAt(0))) {
                int colon = text.indexOf(':');
                return colon > 0 ? text.substring(0, colon).trim() : "";
            }
        }
        return "";
    }

    public static String describe(Ctx ctx) {
        return ctx.directive() + " | " + String.join("/", ctx.path())
                + " | " + ctx.slot() + (ctx.flow() ? " | flow" : "");
    }


}
