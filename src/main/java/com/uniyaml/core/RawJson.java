package com.uniyaml.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * YAML 节点 → 纯 JSON 值（Map / List / String / Number / Boolean / null）。
 *
 * <p>{@code datapack} 的原样透传、{@code loot} 的 {@code table:} 逃生口、
 * {@code worldgen} 的原始特征都走这一份转换：只做类型收敛，不猜字段。</p>
 */
public final class RawJson {

    private RawJson() {
    }

    public record Result(boolean ok, Object value) {

        public static Result of(Object value) {
            return new Result(true, value);
        }

        public static Result invalid() {
            return new Result(false, null);
        }
    }

    public static Result tree(YamlNode node, List<Diagnostic> diagnostics) {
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
            case YamlInclude include -> {
                diagnostics.add(Diagnostic.error("UY026", include.span(),
                        "未展开的 include：`" + include.target() + "`"));
                yield Result.invalid();
            }
        };
    }
}
