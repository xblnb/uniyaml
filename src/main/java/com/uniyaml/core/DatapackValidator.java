package com.uniyaml.core;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * {@code datapack:} 指令：把任意数据包 / 资源包 JSON 直接写在 YAML 里。
 *
 * <p>YAML 是 JSON 的超集——原始 JSON 可以原样粘贴进来；同时还能用锚点、合并键、
 * 注释来复用片段。这条指令负责补 schema 覆盖不到的一切：进度、结构、模型、
 * blockstate、函数（后续再加文本文件）等。</p>
 *
 * <pre>
 * datapack:
 *   data/uniyaml/advancement/root.json:
 *     display:
 *       title: 红宝石
 *       icon: {id: uniyaml:ruby}
 * </pre>
 */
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
                if (!(entry.value() instanceof YamlScalar scalar)
                        || !(scalar.value() instanceof String text)) {
                    diagnostics.add(Diagnostic.error("UY025", entry.value().span(),
                            "`.mcfunction` 的值必须是字符串（函数正文）"));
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
}
