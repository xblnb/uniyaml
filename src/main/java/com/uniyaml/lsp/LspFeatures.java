package com.uniyaml.lsp;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

import com.uniyaml.core.Directive;
import com.uniyaml.core.DirectiveRegistry;
import com.uniyaml.core.Phase;
import com.uniyaml.core.SourceFile;
import com.uniyaml.core.SourceSpan;
import com.uniyaml.core.YamlEntry;
import com.uniyaml.core.YamlMap;
import com.uniyaml.core.YamlReader;
import com.uniyaml.core.YamlScalar;
import com.uniyaml.core.YamlSeq;
import com.uniyaml.core.contract.ContractLibrary;
import com.uniyaml.core.recipe.RecipeField;
import com.uniyaml.core.recipe.RecipeSchemas;
import com.uniyaml.core.recipe.RecipeType;
import com.uniyaml.core.template.TemplateStore;

/**
 * LSP 的补全 / 悬停 / 跳转。放在单独文件里，主循环只负责分发。
 *
 * <p>三件事都建立在同一套数据上：指令表、契约、配方 schema、模板定义。
 * 没有为新功能引入新的"约定"。</p>
 */
public final class LspFeatures {

    private LspFeatures() {
    }

    public record Doc(String uri, Path path, String text) {
        public List<String> lines() {
            return List.of(text.split("\n", -1));
        }
    }

    // ---------------------------------------------------------------- 补全

    public static List<Object> completion(Doc doc, int line, int character, Path workspaceRoot) {
        List<String> lines = doc.lines();
        String current = line < lines.size() ? lines.get(line) : "";
        String prefix = current.substring(0, Math.min(character, current.length()));

        if (prefix.matches(".*\\btype:\\s*[^#]*")) {
            return typeItems();
        }
        if (prefix.matches(".*\\btemplates?:\\s*[^#]*")) {
            return templateItems(doc, workspaceRoot);
        }

        int typeIndex = enclosingTypeIndex(lines, line);
        if (typeIndex >= 0) {
            String type = valueOf(lines.get(typeIndex), "type");
            List<Object> fields = fieldItems(lines, typeIndex, type);
            if (!fields.isEmpty()) {
                return fields;
            }
        }
        return directiveItems();
    }

    private static List<Object> directiveItems() {
        List<Object> items = new ArrayList<>();
        for (Directive directive : DirectiveRegistry.builtin().all()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("label", directive.id());
            item.put("kind", 9);
            item.put("detail", directive.kind().label() + " · "
                    + Phase.of(directive.id()).label());
            item.put("documentation", Map.of("kind", "markdown", "value",
                    directive.doc() + (directive.example().isBlank() ? ""
                            : "\n\n```yaml\n" + directive.example() + "\n```")));
            items.add(item);
        }
        return items;
    }

    private static List<Object> typeItems() {
        List<Object> items = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (RecipeType type : RecipeSchemas.all()) {
            seen.add(type.id());
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("label", type.id());
            item.put("kind", 12);
            item.put("detail", "内置类型 · " + type.fields().size() + " 个字段");
            items.add(item);
        }
        ContractLibrary.INSTANCE.all().forEach((id, entry) -> {
            if (seen.add(id)) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("label", id);
                item.put("kind", 12);
                item.put("detail", "契约类型 · " + entry.fields().size() + " 个字段");
                items.add(item);
            }
        });
        return items;
    }

    private static List<Object> templateItems(Doc doc, Path workspaceRoot) {
        Set<String> names = new TreeSet<>(templateNames(doc.text(), doc.path()));
        for (Map.Entry<String, String> entry : documentTexts().entrySet()) {
            if (!entry.getKey().equals(doc.uri)) {
                names.addAll(templateNames(entry.getValue(), null));
            }
        }
        if (names.isEmpty() && workspaceRoot != null) {
            names.addAll(workspaceTemplateNames(workspaceRoot));
        }
        List<Object> items = new ArrayList<>();
        for (String name : names) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("label", name);
            item.put("kind", 12);
            item.put("detail", "模板");
            items.add(item);
        }
        return items;
    }

    private static List<Object> fieldItems(List<String> lines, int typeIndex, String type) {
        String typeIndent = indentOf(lines.get(typeIndex));
        Set<String> present = new LinkedHashSet<>();
        for (int i = typeIndex + 1; i < lines.size(); i++) {
            String text = lines.get(i);
            if (text.trim().isEmpty()) {
                continue;
            }
            String indent = indentOf(text);
            if (indent.length() <= typeIndent.length()) {
                break;
            }
            String key = keyOf(text);
            if (!key.isEmpty()) {
                present.add(key);
            }
        }

        List<Object> items = new ArrayList<>();
        Optional<RecipeType> builtin = RecipeSchemas.all().stream()
                .filter(candidate -> candidate.id().equals(type))
                .findFirst();
        if (builtin.isPresent()) {
            for (RecipeField field : builtin.get().fields()) {
                if (present.contains(field.name())) {
                    continue;
                }
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("label", field.name());
                item.put("kind", 5);
                item.put("detail", (field.required() ? "必填" : "可选")
                        + " · " + field.kind().name().toLowerCase(java.util.Locale.ROOT));
                StringBuilder docText = new StringBuilder(field.doc());
                if (!field.enumValues().isEmpty()) {
                    docText.append("\n\n可选值: ").append(String.join(", ", field.enumValues()));
                }
                item.put("documentation", Map.of("kind", "markdown",
                        "value", docText.toString()));
                items.add(item);
            }
        }
        ContractLibrary.INSTANCE.get(type).ifPresent(contract -> {
            for (ContractLibrary.Field field : contract.fields()) {
                if (present.contains(field.name())) {
                    return;
                }
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("label", field.name());
                item.put("kind", 5);
                item.put("detail", (field.required() ? "必填" : "可选")
                        + " · " + field.shape().name().toLowerCase(java.util.Locale.ROOT));
                StringBuilder docText = new StringBuilder("契约字段");
                if (!field.elementKeys().isEmpty()) {
                    docText.append("\n\n元素可用键: ")
                            .append(String.join(", ", field.elementKeys()));
                }
                item.put("documentation", Map.of("kind", "markdown",
                        "value", docText.toString()));
                items.add(item);
            }
        });
        return items;
    }

    // ---------------------------------------------------------------- 悬停

    public static Object hover(Doc doc, int line, int character, Path workspaceRoot) {
        List<String> lines = doc.lines();
        if (line < 0 || line >= lines.size()) {
            return null;
        }
        String text = lines.get(line);
        String token = tokenAt(text, character);
        if (token.isEmpty()) {
            return null;
        }

        String markdown = null;
        var directive = DirectiveRegistry.builtin().get(token);
        if (directive.isPresent()) {
            markdown = "**" + token + "** — " + directive.get().kind().label()
                    + " · " + Phase.of(token).label() + "\n\n" + directive.get().doc();
            if (!directive.get().example().isBlank()) {
                markdown += "\n\n```yaml\n" + directive.get().example() + "\n```";
            }
        }

        if (markdown == null && isTemplateReference(text, token)) {
            var location = findTemplateLocation(doc, token, workspaceRoot);
            markdown = location == null
                    ? "模板 `" + token + "`（未找到定义）"
                    : "模板 `" + token + "`，定义于 " + location.label();
        }

        if (markdown == null) {
            int typeIndex = enclosingTypeIndex(lines, line);
            if (typeIndex >= 0) {
                String type = valueOf(lines.get(typeIndex), "type");
                markdown = fieldHover(type, token);
            }
        }

        if (markdown == null) {
            Optional<RecipeType> type = RecipeSchemas.all().stream()
                    .filter(candidate -> candidate.id().equals(token))
                    .findFirst();
            if (type.isPresent()) {
                markdown = typeHover(type.get());
            }
        }

        if (markdown == null) {
            ContractLibrary.INSTANCE.get(token).ifPresent(contract -> {
                // 类型名悬停由上面处理；这里只兜底
            });
            if (ContractLibrary.INSTANCE.get(token).isPresent()) {
                markdown = contractHover(ContractLibrary.INSTANCE.get(token).orElseThrow());
            }
        }

        if (markdown == null) {
            return null;
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("contents", Map.of("kind", "markdown", "value", markdown));
        result.put("range", range(line, tokenStart(text, character), line,
                tokenStart(text, character) + token.length()));
        return result;
    }

    private static String fieldHover(String type, String token) {
        Optional<RecipeType> builtin = RecipeSchemas.all().stream()
                .filter(candidate -> candidate.id().equals(type))
                .findFirst();
        if (builtin.isPresent()) {
            for (RecipeField field : builtin.get().fields()) {
                if (field.name().equals(token)) {
                    StringBuilder text = new StringBuilder("**" + token + "** · ");
                    text.append(field.required() ? "必填" : "可选")
                            .append(" · ")
                            .append(field.kind().name().toLowerCase(java.util.Locale.ROOT));
                    text.append("\n\n").append(field.doc());
                    if (!field.enumValues().isEmpty()) {
                        text.append("\n\n可选值: ").append(String.join(", ", field.enumValues()));
                    }
                    return text.toString();
                }
            }
        }
        return ContractLibrary.INSTANCE.get(type)
                .flatMap(contract -> contract.field(token))
                .map(field -> {
                    StringBuilder text = new StringBuilder("**" + token + "** · ");
                    text.append(field.required() ? "必填" : "可选")
                            .append(" · ")
                            .append(field.shape().name().toLowerCase(java.util.Locale.ROOT));
                    text.append("\n\n契约字段（自动探测）");
                    if (!field.elementKeys().isEmpty()) {
                        text.append("\n\n元素可用键: ")
                                .append(String.join(", ", field.elementKeys()));
                    }
                    return text.toString();
                })
                .orElse(null);
    }

    private static String typeHover(RecipeType type) {
        StringBuilder text = new StringBuilder("**" + type.id() + "** · 内置配方类型\n\n");
        for (RecipeField field : type.fields()) {
            text.append("- `").append(field.name()).append("` ")
                    .append(field.required() ? "（必填）" : "（可选）")
                    .append("\n");
        }
        return text.toString();
    }

    private static String contractHover(ContractLibrary.Entry entry) {
        StringBuilder text = new StringBuilder("**" + entry.typeId() + "** · 契约类型\n\n");
        for (ContractLibrary.Field field : entry.fields()) {
            text.append("- `").append(field.name()).append("` ")
                    .append(field.required() ? "（必填）" : "（可选）")
                    .append("\n");
        }
        return text.toString();
    }

    // ---------------------------------------------------------------- 跳转

    public record Location(String label, String uri, Map<String, Object> range) {
    }

    public static List<Object> definition(Doc doc, int line, int character, Path workspaceRoot) {
        List<String> lines = doc.lines();
        if (line < 0 || line >= lines.size()) {
            return List.of();
        }
        String text = lines.get(line);
        List<String> names = templateReferenceNames(text);
        if (names.isEmpty()) {
            return List.of();
        }

        List<Object> locations = new ArrayList<>();
        for (String name : names) {
            Location location = findTemplateLocation(doc, name, workspaceRoot);
            if (location == null) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("uri", location.uri());
            item.put("range", location.range());
            locations.add(item);
        }
        return locations;
    }

    private static Location findTemplateLocation(Doc doc, String name, Path workspaceRoot) {
        Location inCurrent = templateLocation(doc.text(), doc.uri(), name);
        if (inCurrent != null) {
            return inCurrent;
        }
        for (Map.Entry<String, String> entry : documentTexts().entrySet()) {
            if (entry.getKey().equals(doc.uri)) {
                continue;
            }
            Location location = templateLocation(entry.getValue(), entry.getKey(), name);
            if (location != null) {
                return location;
            }
        }
        if (workspaceRoot != null) {
            return workspaceTemplateLocation(workspaceRoot, name);
        }
        return null;
    }

    private static Location templateLocation(String text, String uri, String name) {
        try {
            var read = YamlReader.read(new SourceFile(Path.of("hover.yaml"), text));
            if (!(read.root() instanceof YamlMap root)) {
                return null;
            }
            YamlEntry definitions = root.entry("_templates").orElse(null);
            if (definitions == null || !(definitions.value() instanceof YamlMap map)) {
                return null;
            }
            for (YamlEntry entry : map.entries()) {
                if (entry.key().equals(name)) {
                    SourceSpan span = entry.keySpan();
                    return new Location(span.shortLocation(), uri,
                            range(span.startLine() - 1, span.startColumn() - 1,
                                    span.endLine() - 1, span.endColumn() - 1));
                }
            }
        } catch (Exception ignored) {
            // 解析失败就当没有
        }
        return null;
    }

    private static Location workspaceTemplateLocation(Path workspaceRoot, String name) {
        Path scripts = workspaceRoot.resolve("config/uniyaml/scripts");
        if (!Files.isDirectory(scripts)) {
            return null;
        }
        try (var walk = Files.walk(scripts)) {
            for (Path file : walk.filter(Files::isRegularFile)
                    .filter(path -> {
                        String nameLower = path.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
                        return nameLower.endsWith(".yaml") || nameLower.endsWith(".yml");
                    }).limit(500).toList()) {
                String text = Files.readString(file, StandardCharsets.UTF_8);
                String uri = file.toUri().toString();
                Location location = templateLocation(text, uri, name);
                if (location != null) {
                    return location;
                }
            }
        } catch (Exception ignored) {
            // 扫描失败就当没有
        }
        return null;
    }

    private static Set<String> workspaceTemplateNames(Path workspaceRoot) {
        Set<String> names = new TreeSet<>();
        Path scripts = workspaceRoot.resolve("config/uniyaml/scripts");
        if (!Files.isDirectory(scripts)) {
            return names;
        }
        try (var walk = Files.walk(scripts)) {
            for (Path file : walk.filter(Files::isRegularFile).limit(500).toList()) {
                String nameLower = file.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
                if (!nameLower.endsWith(".yaml") && !nameLower.endsWith(".yml")) {
                    continue;
                }
                names.addAll(templateNames(Files.readString(file, StandardCharsets.UTF_8), file));
            }
        } catch (Exception ignored) {
            // 扫描失败就当没有
        }
        return names;
    }

    public static Set<String> templateNames(String text, Path path) {
        Set<String> names = new TreeSet<>();
        try {
            var read = YamlReader.read(new SourceFile(path == null ? Path.of("doc.yaml") : path, text));
            if (read.root() instanceof YamlMap root) {
                YamlEntry definitions = root.entry("_templates").orElse(null);
                if (definitions != null && definitions.value() instanceof YamlMap map) {
                    map.entries().forEach(entry -> names.add(entry.key()));
                }
            }
        } catch (Exception ignored) {
            // 解析失败就当没有
        }
        return names;
    }

    // ---------------------------------------------------------------- 工具

    private static Map<String, String> documentTexts() {
        return LspDocuments.ALL;
    }

    static String tokenAt(String line, int character) {
        int index = Math.min(character, line.length());
        int start = index;
        while (start > 0 && isTokenChar(line.charAt(start - 1))) {
            start--;
        }
        int end = index;
        while (end < line.length() && isTokenChar(line.charAt(end))) {
            end++;
        }
        // "recipes:" 这种键尾的冒号不属于标识符
        while (end > start && line.charAt(end - 1) == ':') {
            end--;
        }
        return line.substring(start, end);
    }

    static int tokenStart(String line, int character) {
        int index = Math.min(character, line.length());
        int start = index;
        while (start > 0 && isTokenChar(line.charAt(start - 1))) {
            start--;
        }
        return start;
    }

    private static boolean isTokenChar(char c) {
        return Character.isLetterOrDigit(c) || c == '_' || c == ':' || c == '.' || c == '/'
                || c == '#' || c == '-' || c == '$' || c == '{' || c == '}';
    }

    private static String indentOf(String line) {
        int index = 0;
        while (index < line.length() && line.charAt(index) == ' ') {
            index++;
        }
        return line.substring(0, index);
    }

    private static String keyOf(String line) {
        String trimmed = line.trim();
        int colon = trimmed.indexOf(':');
        if (colon <= 0) {
            return "";
        }
        return trimmed.substring(0, colon).trim();
    }

    private static String valueOf(String line, String key) {
        String trimmed = line.trim();
        if (!trimmed.startsWith(key + ":")) {
            return "";
        }
        return trimmed.substring(key.length() + 1).trim();
    }

    /** 往上找当前块里的 type: 行；找不到返回 -1。 */
    static int enclosingTypeIndex(List<String> lines, int line) {
        if (line < 0 || line >= lines.size()) {
            return -1;
        }
        String cursorIndent = indentOf(lines.get(line));
        for (int i = line - 1; i >= 0; i--) {
            String candidate = lines.get(i);
            if (candidate.trim().isEmpty()) {
                continue;
            }
            String indent = indentOf(candidate);
            if (indent.length() < cursorIndent.length()
                    && !candidate.trim().startsWith("-")
                    && keyOf(candidate).isEmpty()) {
                return -1;
            }
            if (candidate.trim().startsWith("type:")
                    && indent.length() <= cursorIndent.length()) {
                return i;
            }
            if (indent.length() < cursorIndent.length() - 4) {
                return -1;
            }
        }
        return -1;
    }

    private static boolean isTemplateReference(String line, String token) {
        return line.contains("template:") && !token.equals("template")
                && !token.equals("templates");
    }

    private static List<String> templateReferenceNames(String line) {
        List<String> names = new ArrayList<>();
        String trimmed = line.trim();
        if (trimmed.startsWith("template:")) {
            String value = trimmed.substring("template:".length()).trim();
            if (!value.isEmpty() && !value.startsWith("#")) {
                names.add(stripQuotes(value));
            }
        } else if (trimmed.startsWith("templates:")) {
            String value = trimmed.substring("templates:".length()).trim();
            if (value.startsWith("[")) {
                for (String part : value.replace("[", "").replace("]", "").split(",")) {
                    if (!part.trim().isEmpty()) {
                        names.add(stripQuotes(part.trim()));
                    }
                }
            }
        }
        return names;
    }

    private static String stripQuotes(String value) {
        if (value.length() >= 2 && (value.startsWith("\"") && value.endsWith("\"")
                || value.startsWith("'") && value.endsWith("'"))) {
            return value.substring(1, value.length() - 1);
        }
        return value;
    }

    static Map<String, Object> range(int startLine, int startCharacter, int endLine,
                                     int endCharacter) {
        Map<String, Object> start = new LinkedHashMap<>();
        start.put("line", startLine);
        start.put("character", startCharacter);
        Map<String, Object> end = new LinkedHashMap<>();
        end.put("line", endLine);
        end.put("character", endCharacter);
        Map<String, Object> range = new LinkedHashMap<>();
        range.put("start", start);
        range.put("end", end);
        return range;
    }
}
