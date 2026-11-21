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

/**
 * 补全的语义上下文：把"光标位置"解析成 **指令 / 键路径 / 槽位 / 风格**。
 *
 * <p>成熟 LSP（yaml-language-server、vscode-json-languageservice、rust-analyzer）都先用 AST
 * 求出祖先路径，再问 schema"这个路径下允许什么"；而不是盯着当前行做正则。
 * 这里补的就是这一层：位置 → 最内层节点 → 祖先键路径 + 键槽/值槽。</p>
 *
 * <p>AST 解析失败（写到一半的 YAML）时退回"按行找最近的 `key:`"，但仍然保留已知的祖先路径，
 * 不会因为一次语法错就把整份文档的上下文丢掉。</p>
 */
public final class CompletionContext {

    public enum Slot {
        /** 顶层键位置（可以写指令）。 */
        KEY,
        /** 某个键的值位置。 */
        VALUE,
        /** 序列项位置（`- ...`）。 */
        SEQ_ITEM,
        /** 认不出来。 */
        UNKNOWN
    }

    /**
     * @param path      祖先键路径，例如 {@code ["recipes","uniyaml:a","type"]}
     * @param slot      当前光标在键槽还是值槽
     * @param key       最近一层键名（值槽时就是它自己的键）
     * @param directive 顶层指令（{@code recipes} / {@code datapack} / {@code on} …）
     * @param flow      当前行是否是 flow 风格（含 {@code {} 或 []}）
     * @param parsed    AST 是否可用
     */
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

        // AST 定位不到（典型：`key: ` 空值、`type: minecraft:` 这种写到一半的非法 YAML）→
        // 按缩进把祖先键路径重建出来，仍然交给路径分派，而不是退回"只看当前行"。
        List<String> fallbackPath = new ArrayList<>(indentPath(lines, line, lineKey));
        // flow 里同一行有两个键（`give: {item: `）：外层键在 `{` 之前，要补进路径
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

    /**
     * 按缩进重建祖先键路径（AST 不可用时的兜底）。
     *
     * <p>缩进更小的行是祖先；{@code - key:} 既代表一个序列项（路径里的 {@code *}），
     * 也可能代表它自己的键（当光标缩进比它更深时）。</p>
     */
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

    /** 同一行 flow 之前的外层键：{@code give: {item: }} 里的 {@code give}。 */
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

    /** 逐层下钻，返回光标所在槽位；同时把祖先键路径填进 {@code path}。 */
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
            // 光标在映射里但不在任何条目上（新的一行）：KEY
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

    /**
     * 行内正在编辑的键。
     *
     * <p>三种形态：{@code key:}（值还没写）、{@code key: value}（值槽）、
     * 以及 {@code ns:path:} 这种**键里带冒号**的（标签 id、`datapack:` 路径）。</p>
     */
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
    /** 顶层指令：向上找缩进为 0 的那一行。 */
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

    /** 调试用：{@code 指令/路径/槽位}。 */
    public static String describe(Ctx ctx) {
        return ctx.directive() + " | " + String.join("/", ctx.path())
                + " | " + ctx.slot() + (ctx.flow() ? " | flow" : "");
    }


}
