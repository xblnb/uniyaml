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
            Pattern.compile("^(data|assets)/[a-z0-9_.-]+/[A-Za-z0-9_./-]+\\.json$");

    private DatapackValidator() {
    }

    public static Map<String, String> validate(YamlMap node, List<Diagnostic> diagnostics) {
        Map<String, String> emitted = new LinkedHashMap<>();

        for (YamlEntry entry : node.entries()) {
            String path = entry.key();

            if (!PATH.matcher(path).matches() || path.contains("..")) {
                diagnostics.add(Diagnostic.error("UY025", entry.keySpan(),
                                "数据包路径 `" + path + "` 不合法")
                        .withHint("格式为 data/<命名空间>/...、assets/<命名空间>/...，以 .json 结尾，"
                                + "命名空间全小写，例如 data/uniyaml/loot_table/blocks/ruby_ore.json"));
                continue;
            }

            RawJson.Result result = RawJson.tree(entry.value(), diagnostics);
            if (result.ok()) {
                emitted.put(path, JsonWriter.write(result.value()));
            }
        }

        return emitted;
    }
}
