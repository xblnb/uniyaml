package com.uniyaml.core.template;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.uniyaml.core.Diagnostic;
import com.uniyaml.core.SourceSpan;
import com.uniyaml.core.YamlEntry;
import com.uniyaml.core.YamlMap;
import com.uniyaml.core.YamlNode;
import com.uniyaml.core.YamlScalar;
import com.uniyaml.core.YamlSeq;

/** User-defined script templates. */
public final class TemplateStore {

    public record Template(String name, YamlMap body, SourceSpan origin) {
    }

    private final Map<String, Template> templates = new LinkedHashMap<>();

    public int size() {
        return templates.size();
    }

    public Template get(String name) {
        return templates.get(name);
    }

    public List<String> names() {
        return List.copyOf(templates.keySet());
    }

    public void clear() {
        templates.clear();
    }

    public void collect(YamlNode root, List<Diagnostic> diagnostics) {
        if (!(root instanceof YamlMap map)) {
            return;
        }
        YamlEntry entry = map.entry("_templates").orElse(null);
        if (entry == null) {
            return;
        }
        if (!(entry.value() instanceof YamlMap definitions)) {
            diagnostics.add(Diagnostic.error("UY046", entry.value().span(),
                    "`_templates` 期望映射（名字 -> 片段）"));
            return;
        }
        for (YamlEntry definition : definitions.entries()) {
            if (!(definition.value() instanceof YamlMap body)) {
                diagnostics.add(Diagnostic.error("UY046", definition.value().span(),
                        "模板 `" + definition.key() + "` 期望映射"));
                continue;
            }
            Template previous = templates.get(definition.key());
            if (previous != null) {
                diagnostics.add(Diagnostic.warning("UY047", definition.keySpan(),
                                "模板 `" + definition.key() + "` 重复定义，保留先定义的那个")
                        .withHint("先定义在 " + previous.origin().shortLocation()));
                continue;
            }
            templates.put(definition.key(), new Template(definition.key(), body,
                    definition.keySpan()));
        }
    }

    public String signature() {
        StringBuilder text = new StringBuilder();
        templates.values().forEach(template -> text.append(template.name()).append('=')
                .append(template.body().entries().size()).append(';'));
        return text.toString();
    }


    public YamlNode expand(YamlNode node, List<Diagnostic> diagnostics) {
        return expand(node, diagnostics, new ArrayList<>());
    }

    private static boolean looksLikeReference(YamlNode node) {
        return node instanceof YamlScalar scalar && scalar.value() instanceof String text
                && !text.contains(":");
    }

    private static boolean looksLikeReferenceList(YamlNode node) {
        if (!(node instanceof YamlSeq seq)) {
            return false;
        }
        return seq.items().stream().allMatch(item -> item instanceof YamlScalar scalar
                && scalar.value() instanceof String text && !text.contains(":"));
    }

    private YamlNode expand(YamlNode node, List<Diagnostic> diagnostics, List<String> stack) {
        if (node instanceof YamlSeq seq) {
            List<YamlNode> items = new ArrayList<>();
            for (YamlNode item : seq.items()) {
                items.add(expand(item, diagnostics, stack));
            }
            return new YamlSeq(items, seq.span());
        }
        if (!(node instanceof YamlMap map)) {
            return node;
        }

        List<YamlEntry> children = new ArrayList<>();
        for (YamlEntry entry : map.entries()) {
            children.add(new YamlEntry(entry.key(), entry.keySpan(),
                    expand(entry.value(), diagnostics, stack)));
        }
        YamlMap expanded = new YamlMap(children, map.span());

        YamlEntry reference = expanded.entry("template").orElse(null);
        YamlEntry references = expanded.entry("templates").orElse(null);
        if (reference != null && !looksLikeReference(reference.value())) {
            reference = null;
        }
        if (references != null && !looksLikeReferenceList(references.value())) {
            references = null;
        }
        if (reference == null && references == null) {
            return expanded;
        }

        List<String> names = new ArrayList<>();
        if (reference != null) {
            if (reference.value() instanceof YamlScalar scalar && scalar.value() instanceof String name) {
                names.add(name);
            } else {
                diagnostics.add(Diagnostic.error("UY046", reference.value().span(),
                        "`template` 期望模板名字符串"));
            }
        }
        if (references != null) {
            if (references.value() instanceof YamlSeq seq) {
                for (YamlNode item : seq.items()) {
                    if (item instanceof YamlScalar scalar && scalar.value() instanceof String name) {
                        names.add(name);
                    }
                }
            } else {
                diagnostics.add(Diagnostic.error("UY046", references.value().span(),
                        "`templates` 期望模板名列表"));
            }
        }

        List<YamlEntry> merged = new ArrayList<>();
        for (String name : names) {
            Template template = templates.get(name);
            if (template == null) {
                diagnostics.add(Diagnostic.error("UY044", reference == null
                                ? references.value().span() : reference.value().span(),
                                "找不到模板 `" + name + "`")
                        .withHint(templates.isEmpty() ? "本项目还没有 `_templates` 定义"
                                : "可用模板: " + String.join(", ", names())));
                continue;
            }
            if (stack.contains(name)) {
                diagnostics.add(Diagnostic.error("UY045", template.origin(),
                                "模板循环引用: " + String.join(" -> ", stack) + " -> " + name));
                continue;
            }
            stack.add(name);
            YamlMap body = (YamlMap) expand(template.body(), diagnostics, stack);
            stack.remove(stack.size() - 1);

            for (YamlEntry entry : body.entries()) {
                if ((entry.key().equals("template") && looksLikeReference(entry.value()))
                        || (entry.key().equals("templates") && looksLikeReferenceList(entry.value()))) {
                    continue;
                }
                if (merged.stream().noneMatch(existing -> existing.key().equals(entry.key()))) {
                    merged.add(entry);
                }
            }
        }

        for (YamlEntry entry : expanded.entries()) {
            if ((entry.key().equals("template") && looksLikeReference(entry.value()))
                    || (entry.key().equals("templates") && looksLikeReferenceList(entry.value()))) {
                continue;
            }
            merged.removeIf(existing -> existing.key().equals(entry.key()));
            merged.add(entry);
        }

        return new YamlMap(merged, map.span());
    }
}
