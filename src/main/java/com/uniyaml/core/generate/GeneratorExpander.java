package com.uniyaml.core.generate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.uniyaml.core.Diagnostic;
import com.uniyaml.core.Directive;
import com.uniyaml.core.DirectiveRegistry;
import com.uniyaml.core.SourceSpan;
import com.uniyaml.core.YamlEntry;
import com.uniyaml.core.YamlMap;
import com.uniyaml.core.YamlNode;
import com.uniyaml.core.YamlScalar;
import com.uniyaml.core.YamlSeq;
import com.uniyaml.core.registry.RegistrySnapshot;

/**
 * 声明式生成器：{@code generate:} 按数据源批量展开成普通指令。
 *
 * <p>只做 <b>${变量} 替换</b>——没有算术、没有条件、没有方法调用。
 * 这样展开结果在编译期完全可枚举，schema/契约/引用校验都能照常工作。</p>
 *
 * <pre>
 * generate:
 *   - for_each:
 *       items: [minecraft:iron_ingot, minecraft:gold_ingot]
 *     as: metal
 *     recipes:
 *       "uniyaml:smelt_${path}":
 *         type: minecraft:smelting
 *         ingredient: {item: "${metal}"}
 *         result: {id: "minecraft:iron_ingot"}
 * </pre>
 */
public final class GeneratorExpander {

    /** 允许的数据源键。 */
    private static final List<String> SOURCES = List.of("items", "tag");

    private GeneratorExpander() {
    }

    public static YamlMap expand(YamlMap root, DirectiveRegistry registry, List<Diagnostic> diagnostics) {
        List<YamlEntry> entries = new ArrayList<>();
        for (YamlEntry entry : root.entries()) {
            if (!"generate".equals(entry.key())) {
                entries.add(entry);
                continue;
            }
            entries.addAll(expandGenerate(entry, registry, diagnostics));
        }
        return new YamlMap(entries, root.span());
    }

    private static List<YamlEntry> expandGenerate(YamlEntry entry, DirectiveRegistry registry,
                                                  List<Diagnostic> diagnostics) {
        List<YamlEntry> result = new ArrayList<>();
        if (!(entry.value() instanceof YamlSeq blocks)) {
            diagnostics.add(Diagnostic.error("UY004", entry.value().span(),
                    "`generate` 期望列表"));
            return result;
        }

        for (YamlNode node : blocks.items()) {
            if (!(node instanceof YamlMap block)) {
                diagnostics.add(Diagnostic.error("UY004", node.span(), "`generate` 的每一项应是映射"));
                continue;
            }

            List<String> values = expandSource(block, entry, diagnostics);
            if (values == null) {
                continue;
            }
            String variable = variableName(block);
            if (variable == null) {
                continue;
            }

            for (String value : values) {
                List<String> tokens = tokenize(value);
                for (YamlEntry payload : block.entries()) {
                    if (payload.key().equals("for_each") || payload.key().equals("as")) {
                        continue;
                    }
                    if (registry.get(payload.key()).isEmpty()) {
                        diagnostics.add(Diagnostic.error("UY053", payload.keySpan(),
                                        "`generate` 块里只能是已知指令，`" + payload.key() + "` 不是")
                                .withHint("可用指令: " + String.join(", ", registry.ids())));
                        continue;
                    }
                    YamlNode substituted = substitute(payload.value(), variable, tokens,
                            payload.value().span(), diagnostics);
                    result.add(new YamlEntry(payload.key(), payload.keySpan(), substituted));
                }
            }
        }
        return result;
    }

    /** 返回数据源里的一个或多个值；失败返回 null。 */
    private static List<String> expandSource(YamlMap block, YamlEntry entry, List<Diagnostic> diagnostics) {
        YamlEntry forEach = block.entry("for_each").orElse(null);
        if (forEach == null) {
            diagnostics.add(Diagnostic.error("UY003", block.span(), "`generate` 块缺少 `for_each`"));
            return null;
        }
        if (!(forEach.value() instanceof YamlMap source)) {
            diagnostics.add(Diagnostic.error("UY004", forEach.value().span(), "`for_each` 期望映射"));
            return null;
        }
        for (String key : source.entries().stream().map(YamlEntry::key).toList()) {
            if (!SOURCES.contains(key)) {
                diagnostics.add(Diagnostic.error("UY002", source.span(),
                                "`for_each` 没有数据源 `" + key + "`")
                        .withHint("可用数据源: " + String.join(", ", SOURCES)));
                return null;
            }
        }

        if (source.entry("items").isPresent()) {
            YamlNode items = source.entry("items").orElseThrow().value();
            if (!(items instanceof YamlSeq seq)) {
                diagnostics.add(Diagnostic.error("UY004", items.span(), "`for_each.items` 期望列表"));
                return null;
            }
            List<String> values = new ArrayList<>();
            for (YamlNode item : seq.items()) {
                if (item instanceof YamlScalar scalar && scalar.value() instanceof String text) {
                    values.add(text);
                }
            }
            return values;
        }

        YamlEntry tagEntry = source.entry("tag").orElse(null);
        if (tagEntry == null || !(tagEntry.value() instanceof YamlScalar scalar)
                || !(scalar.value() instanceof String tag)) {
            diagnostics.add(Diagnostic.error("UY004", source.span(),
                    "`for_each.tag` 期望标签 id 字符串"));
            return null;
        }
        if (!RegistrySnapshot.INSTANCE.loaded()) {
            diagnostics.add(Diagnostic.warning("UY052", tagEntry.value().span(),
                    "`for_each.tag` 需要注册表快照（先启动一次服务端）"));
            return null;
        }
        List<String> items = RegistrySnapshot.INSTANCE.tagItems(tag);
        if (items.isEmpty()) {
            diagnostics.add(Diagnostic.warning("UY054", tagEntry.value().span(),
                            "标签 `" + tag + "` 在快照里没有内容，生成 0 条")
                    .withHint("确认标签名，或该模组已安装；快照更新：启动一次服务端"));
        }
        return items;
    }

    private static String variableName(YamlMap block) {
        YamlEntry as = block.entry("as").orElse(null);
        if (as == null) {
            return "item";
        }
        if (as.value() instanceof YamlScalar scalar && scalar.value() instanceof String name
                && name.matches("[a-z_][a-z0-9_]*")) {
            return name;
        }
        return null;
    }

    /** item id -> 替换 token：full / path / namespace。 */
    private static List<String> tokenize(String value) {
        String namespace = value.contains(":") ? value.substring(0, value.indexOf(':')) : "minecraft";
        String path = value.contains(":") ? value.substring(value.indexOf(':') + 1) : value;
        return List.of(value, path, namespace);
    }

    private static YamlNode substitute(YamlNode node, String variable, List<String> tokens,
                                       SourceSpan span, List<Diagnostic> diagnostics) {
        if (node instanceof YamlScalar scalar && scalar.value() instanceof String text) {
            String replaced = replace(text, variable, tokens, span, diagnostics);
            return new YamlScalar(replaced, scalar.span());
        }
        if (node instanceof YamlSeq seq) {
            List<YamlNode> items = new ArrayList<>();
            for (YamlNode item : seq.items()) {
                items.add(substitute(item, variable, tokens, span, diagnostics));
            }
            return new YamlSeq(items, seq.span());
        }
        if (node instanceof YamlMap map) {
            List<YamlEntry> entries = new ArrayList<>();
            for (YamlEntry entry : map.entries()) {
                String key = replace(entry.key(), variable, tokens, entry.keySpan(), diagnostics);
                entries.add(new YamlEntry(key, entry.keySpan(),
                        substitute(entry.value(), variable, tokens, span, diagnostics)));
            }
            return new YamlMap(entries, map.span());
        }
        return node;
    }

    private static String replace(String text, String variable, List<String> tokens,
                                  SourceSpan span, List<Diagnostic> diagnostics) {
        if (!text.contains("${")) {
            return text;
        }
        String result = text;
        String[][] options = {
                {"${" + variable + "}", tokens.get(0)},
                {"${" + variable + ".path}", tokens.get(1)},
                {"${" + variable + ".namespace}", tokens.get(2)},
        };
        for (String[] option : options) {
            result = result.replace(option[0], option[1]);
        }
        if (result.contains("${")) {
            diagnostics.add(Diagnostic.error("UY049", span,
                            "生成器只支持 `${" + variable + "}` / `${" + variable + ".path}` / `${"
                                    + variable + ".namespace}` 替换")
                    .withHint("不允许算术、方法调用或条件表达式"));
            return text;
        }
        return result;
    }

    /** 供测试用：检查替换语法是否符合"只替换、不计算"。 */
    public static boolean isPlainSubstitution(String text) {
        int index = text.indexOf("${");
        while (index >= 0) {
            int end = text.indexOf('}', index);
            if (end < 0) {
                return false;
            }
            String body = text.substring(index + 2, end);
            if (body.contains("(") || body.contains(")") || body.contains("+") || body.contains("*")
                    || body.contains("/") || body.contains("?") || body.contains(" ")) {
                return false;
            }
            index = text.indexOf("${", end);
        }
        return true;
    }
}
