package com.uniyaml.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * {@code datapack:} 指令：把任意数据包 / 资源包 JSON 直接写在 YAML 里。
 *
 * <p>YAML 是 JSON 的超集——原始 JSON 可以原样粘贴进来；同时还能用锚点、合并键、
 * 注释来复用片段。这条指令负责补 schema 覆盖不到的一切：战利品表、进度、世界生成、
 * 模型、blockstate、函数（后续再加文本文件）等。</p>
 *
 * <pre>
 * datapack:
 *   data/uniyaml/loot_table/blocks/ruby_ore.json:
 *     type: minecraft:block
 *     pools: [ ... ]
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

            Result result = tree(entry.value(), diagnostics);
            if (result.ok()) {
                emitted.put(path, JsonWriter.write(result.value()));
            }
        }

        return emitted;
    }

    private record Result(boolean ok, Object value) {

        static Result of(Object value) {
            return new Result(true, value);
        }

        static Result invalid() {
            return new Result(false, null);
        }
    }

    private static Result tree(YamlNode node, List<Diagnostic> diagnostics) {
        return switch (node) {
            case YamlScalar scalar -> {
                Object value = scalar.value();
                if (value == null || value instanceof String || value instanceof Number || value instanceof Boolean) {
                    yield Result.of(value);
                }
                diagnostics.add(Diagnostic.error("UY026", scalar.span(),
                                "不支持的值类型 " + value.getClass().getSimpleName() + "：`" + value + "`")
                        .withHint("YAML 会把日期、二进制等解析成特殊类型；加引号让它变成字符串"));
                yield Result.invalid();
            }
            case YamlSeq seq -> {
                List<Object> items = new ArrayList<>(seq.items().size());
                boolean ok = true;
                for (YamlNode item : seq.items()) {
                    Result child = tree(item, diagnostics);
                    if (child.ok()) {
                        items.add(child.value());
                    } else {
                        ok = false;
                    }
                }
                yield ok ? Result.of(List.copyOf(items)) : Result.invalid();
            }
            case YamlMap map -> {
                Map<String, Object> entries = new LinkedHashMap<>();
                boolean ok = true;
                for (YamlEntry entry : map.entries()) {
                    if (entry.key().equals("<复杂键>")) {
                        diagnostics.add(Diagnostic.error("UY025", entry.keySpan(),
                                "JSON 的键必须是字符串"));
                        ok = false;
                        continue;
                    }
                    Result child = tree(entry.value(), diagnostics);
                    if (child.ok()) {
                        entries.put(entry.key(), child.value());
                    } else {
                        ok = false;
                    }
                }
                yield ok ? Result.of(entries) : Result.invalid();
            }
        };
    }
}
