package com.uniyaml.core;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** Validates raw datapack JSON written through `datapack:`. */
public final class DatapackValidator {

    private static final Pattern PATH =
            Pattern.compile("^(data|assets)/[a-z0-9_.-]+/[A-Za-z0-9_./-]+\\.(json|mcfunction)$");

    private DatapackValidator() {
    }

    public static Map<String, String> validate(YamlMap node, List<Diagnostic> diagnostics) {
        Map<String, String> emitted = new LinkedHashMap<>();
        String namespace = "uniyaml";
        YamlEntry namespaceEntry = node.entry("namespace").orElse(null);
        if (namespaceEntry != null && namespaceEntry.value() instanceof YamlScalar scalar
                && scalar.value() instanceof String text && !text.isBlank()) {
            namespace = text;
        }

        for (YamlEntry entry : node.entries()) {
            String key = entry.key();
            if (key.equals("namespace")) {
                continue;
            }
            String path = DatapackSchema.fullPath(key, namespace);

            if (path.isEmpty() || !PATH.matcher(path).matches() || path.contains("..")) {
                diagnostics.add(Diagnostic.error("UY025", entry.keySpan(),
                                "数据包路径 `" + key + "` 不合法")
                        .withHint("可以写完整路径 data/<命名空间>/...json，或简写 目录/文件名，例如：\n"
                                + "  advancement/root: ...\n  loot_table/blocks/ruby_ore: ...\n"
                                + "  tags/item/ruby: ...\n可用目录："
                                + String.join(", ", DatapackSchema.DIRECTORIES)));
                continue;
            }

            if (path.endsWith(".mcfunction")) {
                String text = functionBody(entry.value(), entry, diagnostics);
                if (text == null) {
                    continue;
                }
                emitted.put(path, text.endsWith("\n") ? text : text + "\n");
                continue;
            }
            RawJson.Result result = RawJson.tree(entry.value(), diagnostics);
            if (result.ok()) {
                emitted.put(path, JsonWriter.write(result.value()));
                DatapackSchema.validate(path, result.value(), entry.value().span(), diagnostics);
            }
        }

        return emitted;
    }

    /**
     * A function body is a string (one command per line, a block scalar reads best) or a list of
     * command strings; both end up as the same {@code .mcfunction} text.
     */
    private static String functionBody(YamlNode value, YamlEntry entry, List<Diagnostic> diagnostics) {
        if (value instanceof YamlScalar scalar && scalar.value() instanceof String text) {
            return text;
        }
        if (value instanceof YamlSeq seq) {
            StringBuilder body = new StringBuilder();
            for (YamlNode item : seq.items()) {
                if (!(item instanceof YamlScalar scalar) || !(scalar.value() instanceof String line)) {
                    diagnostics.add(Diagnostic.error("UY025", item.span(),
                            com.uniyaml.core.Docs.fmt(
                                    "`.mcfunction` 列表里的每一项都必须是命令字符串",
                                    "Every item of an `.mcfunction` list must be a command string")));
                    return null;
                }
                body.append(line).append('\n');
            }
            return body.toString();
        }
        diagnostics.add(Diagnostic.error("UY025", entry.value().span(),
                com.uniyaml.core.Docs.fmt(
                        "`.mcfunction` 的值必须是字符串（函数正文）或命令字符串列表",
                        "`.mcfunction` expects a function body string or a list of command strings")));
        return null;
    }
}
