package com.uniyaml.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import com.uniyaml.core.registry.RegistrySnapshot;

/**
 * 诊断 → 快速修复。纯文本编辑，不依赖游戏或编辑器。
 *
 * <p>每个修复都给出替换范围（可能为空）和新文本；LSP 只负责转成 WorkspaceEdit。</p>
 */
public final class QuickFixer {

    public record Fix(String title, int startLine, int startColumn, int endLine, int endColumn,
                      String newText) {
    }

    private QuickFixer() {
    }

    /**
     * @param message LSP 诊断消息（已把 hint 拼在第二行起）
     * @param sl/sc/el/ec 0 基行列
     */
    public static List<Fix> fixes(String text, String code, int sl, int sc, int el, int ec,
                                  String message) {
        List<String> lines = List.of(text.split("\n", -1));
        String line = sl >= 0 && sl < lines.size() ? lines.get(sl) : "";
        String spanText = slice(lines, sl, sc, el, ec);
        List<Fix> fixes = new ArrayList<>();
        switch (code) {
            case "UY025" -> pathFix(fixes, lines, line, sl, sc, el, ec, spanText);
            case "UY113" -> defineVariableFix(fixes, lines, message);
            case "UY090" -> datapackShapeFix(fixes, lines, sl, message);
            case "UY092", "UY040" -> nearestFix(fixes, lines, sl, sc, el, ec, spanText, message);
            case "UY003" -> missingFieldFix(fixes, lines, sl, message);
            case "UY024" -> wrapIngredientFix(fixes, lines, sl, sc, el, ec, spanText);
            case "UY006" -> enumFix(fixes, lines, sl, sc, el, ec, spanText, message);
            case "UY026" -> quoteFix(fixes, sl, sc, el, ec, spanText);
            case "UY038" -> deleteLineFix(fixes, lines, sl);
            case "UY008" -> duplicateKeyFix(fixes, lines, sl, spanText);
            case "UY004" -> typeValueFix(fixes, message, sl, sc, el, ec, spanText);
            default -> {
            }
        }
        return fixes;
    }

    // ---------------------------------------------------------------- 各类修复

    private static void defineVariableFix(List<Fix> fixes, List<String> lines, String message) {
        int start = message.indexOf("变量 ");
        int tick = start < 0 ? -1 : message.indexOf((char) 96, start);
        int end = tick < 0 ? -1 : message.indexOf((char) 96, tick + 1);
        if (tick < 0 || end < 0) {
            return;
        }
        String name = message.substring(tick + 1, end);
        if (name.isBlank() || name.indexOf((char) 96) >= 0) {
            return;
        }
        int varsLine = -1;
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).matches("^vars:\\s*$")) {
                varsLine = i;
                break;
            }
        }
        if (varsLine < 0) {
            fixes.add(new Fix("在 vars: 中定义 " + name, 0, 0, 0, 0,
                    "vars:\n  " + name + ": \"\"\n\n"));
            return;
        }
        int insertLine = varsLine + 1;
        while (insertLine < lines.size() && lines.get(insertLine).startsWith("  ")
                && !lines.get(insertLine).isBlank()) {
            insertLine++;
        }
        fixes.add(new Fix("在 vars: 中定义 " + name, insertLine, 0, insertLine, 0,
                "  " + name + ": \"\"\n"));
    }

    private static void pathFix(List<Fix> fixes, List<String> lines, String line,
                                int sl, int sc, int el, int ec, String spanText) {
        String key = spanText.isBlank() ? keyOnLine(line) : spanText;
        key = key.trim().replaceFirst(":$", "").trim();
        if (key.isBlank()) {
            return;
        }
        String fixed = DatapackSchema.fullPath(key, "uniyaml");
        if (fixed.isEmpty()) {
            fixed = "data/uniyaml/" + key.replaceFirst("\\.json$", "") + ".json";
        }
        if (!fixed.equals(key)) {
            int start = spanText.isBlank() ? Math.max(line.indexOf(key), 0) : sc;
            fixes.add(new Fix("补全路径为 `" + fixed + "`", sl, start, sl, start + key.length(),
                    fixed));
        }
    }

    private static void datapackShapeFix(List<Fix> fixes, List<String> lines, int sl,
                                         String message) {
        String block = null;
        String title = null;
        if (message.contains("`criteria`")) {
            block = "criteria:\n  example:\n    trigger: minecraft:impossible";
            title = "添加 `criteria`";
        } else if (message.contains("`pools`")) {
            block = "pools:\n  - rolls: 1\n    entries:\n      - type: minecraft:item\n"
                    + "        name: minecraft:stone";
            title = "添加 `pools`";
        } else if (message.contains("`values`")) {
            block = "values: []";
            title = "添加 `values`";
        } else if (message.contains("`function`")) {
            block = "function: minecraft:set_count";
            title = "添加 `function`";
        } else if (message.contains("`type`")) {
            block = "type: minecraft:crafting_shapeless";
            title = "添加 `type`";
        }
        if (block != null) {
            insertFix(fixes, lines, sl, title, block);
        }
    }

    private static void missingFieldFix(List<Fix> fixes, List<String> lines, int sl,
                                        String message) {
        int end = message.lastIndexOf('`');
        int start = end > 0 ? message.lastIndexOf('`', end - 1) : -1;
        if (start < 0 || end < 0) {
            return;
        }
        String field = message.substring(start + 1, end);
        String block = switch (field) {
            case "type" -> "type: minecraft:crafting_shapeless";
            case "ingredients" -> "ingredients:\n  - item: minecraft:stone";
            case "results" -> "results:\n  - id: minecraft:stone";
            case "result" -> "result: {item: minecraft:stone}";
            case "key" -> "key: {X: minecraft:stone}";
            case "pattern" -> "pattern: [\"X\"]\nkey: {X: minecraft:stone}";
            case "template", "base", "addition" -> field + ": {item: minecraft:stone}";
            default -> field + ": {}";
        };
        insertFix(fixes, lines, sl, "添加 `" + field + "`", block);
    }

    private static void wrapIngredientFix(List<Fix> fixes, List<String> lines, int sl, int sc,
                                          int el, int ec, String spanText) {
        String value = spanText.isBlank() ? valueOnLine(lines, sl) : spanText;
        if (value.isBlank() || value.startsWith("{")) {
            return;
        }
        String wrapped = value.startsWith("#") ? "{tag: " + value.substring(1) + "}"
                : "{item: " + value + "}";
        int start = spanText.isBlank() ? lines.get(sl).indexOf(value) : sc;
        fixes.add(new Fix("包装为 " + wrapped, sl, Math.max(start, 0), sl,
                Math.max(start, 0) + value.length(), wrapped));
    }

    private static void enumFix(List<Fix> fixes, List<String> lines, int sl, int sc, int el,
                                int ec, String spanText, String message) {
        int index = message.indexOf("可选: ");
        if (index < 0) {
            index = message.indexOf("可选：");
        }
        if (index < 0) {
            return;
        }
        String list = message.substring(index + 4).split("\n")[0];
        String first = list.split("[,，]")[0].trim();
        if (first.isEmpty()) {
            return;
        }
        String value = spanText.isBlank() ? valueOnLine(lines, sl) : spanText;
        int start = spanText.isBlank() ? lines.get(sl).indexOf(value) : sc;
        fixes.add(new Fix("改为 `" + first + "`", sl, Math.max(start, 0), sl,
                Math.max(start, 0) + value.length(), first));
    }

    private static void quoteFix(List<Fix> fixes, int sl, int sc, int el, int ec,
                                 String spanText) {
        if (spanText.isBlank() || spanText.startsWith("\"") || spanText.startsWith("'")) {
            return;
        }
        fixes.add(new Fix("加引号，按字符串处理", sl, sc, el, ec, "\"" + spanText + "\""));
    }

    private static void typeValueFix(List<Fix> fixes, String message, int sl, int sc, int el,
                                     int ec, String spanText) {
        if (!message.contains("type") && !message.contains("`type`")) {
            return;
        }
        String value = spanText.isBlank() ? "minecraft:crafting_shapeless" : spanText;
        fixes.add(new Fix("补全为 `" + value + "`", sl, sc, el, ec, value));
    }

    private static void duplicateKeyFix(List<Fix> fixes, List<String> lines, int sl,
                                        String spanText) {
        if (sl < 0 || sl >= lines.size()) {
            return;
        }
        String key = (spanText.isBlank() ? keyOnLine(lines.get(sl)) : spanText.trim())
                .replaceFirst(":$", "").trim();
        String title = "删除重复的 `" + key + ":` 行（子项并入上一处）";
        fixes.add(new Fix(title, sl, 0, sl + 1, 0, ""));
    }

    private static void deleteLineFix(List<Fix> fixes, List<String> lines, int sl) {
        if (sl < 0 || sl >= lines.size()) {
            return;
        }
        fixes.add(new Fix("删除未知字段这一行", sl, 0, sl + 1, 0, ""));
    }

    private static void nearestFix(List<Fix> fixes, List<String> lines, int sl, int sc, int el,
                                   int ec, String spanText, String message) {
        String id = spanText.isBlank() ? lastIdOnLine(lines, sl) : spanText;
        if (id == null || id.isBlank()) {
            return;
        }
        String nearest = nearest(id, RegistrySnapshot.INSTANCE);
        if (nearest == null || nearest.equals(id)) {
            return;
        }
        int start = spanText.isBlank() ? lines.get(sl).indexOf(id) : sc;
        if (start < 0) {
            return;
        }
        fixes.add(new Fix("改为 `" + nearest + "`", sl, start, sl, start + id.length(), nearest));
    }

    private static void insertFix(List<Fix> fixes, List<String> lines, int sl, String title,
                                  String block) {
        String indent = indentOf(lines, sl);
        int insertLine = blockEnd(lines, sl);
        String indented = block.lines()
                .map(text -> text.isEmpty() ? text : indent + text)
                .reduce((a, b) -> a + "\n" + b).orElse("");
        if (insertLine >= lines.size()) {
            int last = Math.max(0, lines.size() - 1);
            int column = lines.isEmpty() ? 0 : lines.get(last).length();
            fixes.add(new Fix(title, last, column, last, column, "\n" + indented));
        } else {
            fixes.add(new Fix(title, insertLine, 0, insertLine, 0, indented + "\n"));
        }
    }

    // ---------------------------------------------------------------- 工具

    private static int blockEnd(List<String> lines, int startLine) {
        String indent = indentOf(lines, startLine);
        int width = indent.length();
        for (int i = startLine + 1; i < lines.size(); i++) {
            String text = lines.get(i);
            if (text.trim().isEmpty()) {
                continue;
            }
            if (indentOfLine(text).length() <= width) {
                return i;
            }
        }
        return lines.size();
    }

    private static String indentOf(List<String> lines, int line) {
        return line >= 0 && line < lines.size() ? indentOfLine(lines.get(line)) : "";
    }

    private static String indentOfLine(String text) {
        int index = 0;
        while (index < text.length() && Character.isWhitespace(text.charAt(index))) {
            index++;
        }
        return text.substring(0, index);
    }

    private static String slice(List<String> lines, int sl, int sc, int el, int ec) {
        if (sl < 0 || sl >= lines.size()) {
            return "";
        }
        if (sl == el) {
            String text = lines.get(sl);
            int from = Math.min(Math.max(sc, 0), text.length());
            int to = Math.min(Math.max(ec, from), text.length());
            return text.substring(from, to);
        }
        return "";
    }

    private static String keyOnLine(String line) {
        int colon = line.indexOf(':');
        if (colon < 0) {
            return line.trim();
        }
        return line.substring(0, colon).trim();
    }

    private static String valueOnLine(List<String> lines, int line) {
        if (line < 0 || line >= lines.size()) {
            return "";
        }
        String text = lines.get(line);
        int colon = text.indexOf(':');
        return colon < 0 ? text.trim() : text.substring(colon + 1).trim().replaceAll("^[\"']|[\"']$", "");
    }

    private static String lastIdOnLine(List<String> lines, int line) {
        if (line < 0 || line >= lines.size()) {
            return null;
        }
        java.util.regex.Matcher matcher = java.util.regex.Pattern
                .compile("#?[a-z0-9_.-]+:[a-z0-9_./-]+").matcher(lines.get(line));
        String last = null;
        while (matcher.find()) {
            last = matcher.group();
        }
        return last;
    }

    private static String nearest(String id, RegistrySnapshot snapshot) {
        List<Set<String>> pools = new ArrayList<>();
        if (id.startsWith("#")) {
            pools.add(snapshot.itemTags());
            pools.add(snapshot.blockTags());
        } else {
            pools.add(snapshot.items());
            pools.add(snapshot.blocks());
            pools.add(snapshot.fluids());
        }
        String best = null;
        int bestDistance = Integer.MAX_VALUE;
        for (Set<String> pool : pools) {
            for (String candidate : pool) {
                int distance = distance(id, candidate);
                if (distance < bestDistance) {
                    bestDistance = distance;
                    best = candidate;
                }
            }
        }
        int limit = Math.max(2, id.length() / 3);
        return bestDistance <= limit ? best : null;
    }

    private static int distance(String a, String b) {
        int[] previous = new int[b.length() + 1];
        int[] current = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) {
            previous[j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            current[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                current[j] = Math.min(Math.min(current[j - 1] + 1, previous[j] + 1),
                        previous[j - 1] + cost);
            }
            int[] swap = previous;
            previous = current;
            current = swap;
        }
        return previous[b.length()];
    }
}
