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

        // AST 定位不到（典型：`key: ` 空值、flow 里还没闭合）→ 用行内键 + 已知指令
        if (!lineKey.isEmpty()) {
            return new Ctx(List.of(lineKey), Slot.VALUE, lineKey, directiveOf(doc, lines, line), flow,
                    false);
        }
        return new Ctx(List.of(), Slot.UNKNOWN, "", "", flow, false);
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

    /** 行内最近的 {@code key:}（光标之前），用于空值/未闭合的 flow。 */
    private static String keyOnLine(String line, int character) {
        String text = line.substring(0, Math.min(character, line.length()));
        String best = "";
        int index = 0;
        while (index < text.length()) {
            int colon = text.indexOf(':', index);
            if (colon < 0) {
                break;
            }
            int start = colon - 1;
            while (start >= 0 && (Character.isLetterOrDigit(text.charAt(start))
                    || text.charAt(start) == '_' || text.charAt(start) == '-'
                    || text.charAt(start) == '.')) {
                start--;
            }
            String token = text.substring(start + 1, colon).trim();
            if (!token.isEmpty()) {
                best = token;
            }
            index = colon + 1;
        }
        return best;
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
