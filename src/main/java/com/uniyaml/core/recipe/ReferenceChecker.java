package com.uniyaml.core.recipe;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.uniyaml.core.Diagnostic;
import com.uniyaml.core.SourceSpan;
import com.uniyaml.core.YamlEntry;
import com.uniyaml.core.YamlMap;
import com.uniyaml.core.YamlNode;
import com.uniyaml.core.YamlScalar;
import com.uniyaml.core.YamlSeq;
import com.uniyaml.core.registry.DeclaredIds;
import com.uniyaml.core.registry.RegistrySnapshot;

/** Checks item/tag references against the snapshot. */
public final class ReferenceChecker {

    private static final Set<String> TAG_KEYS = Set.of("tag");
    private static final Set<String> ITEM_KEYS = Set.of("item", "result", "results", "from", "to", "ingredients",
            "ingredient", "input", "output", "outputs", "base", "addition", "template");
    private static final Set<String> RESULT_KEYS = Set.of("result", "results", "output", "outputs");

    private ReferenceChecker() {
    }

    public static int check(Map<String, Object> json, SourceSpan span, List<Diagnostic> diagnostics) {
        if (!RegistrySnapshot.INSTANCE.loaded()) {
            return 0;
        }
        Set<String> unknownItems = new LinkedHashSet<>();
        Set<String> unknownTags = new LinkedHashSet<>();
        walk(json, span, diagnostics, unknownItems, unknownTags);
        return unknownItems.size() + unknownTags.size();
    }

    public static int check(YamlNode node, List<Diagnostic> diagnostics) {
        if (!RegistrySnapshot.INSTANCE.loaded()) {
            return 0;
        }
        Set<String> unknownItems = new LinkedHashSet<>();
        Set<String> unknownTags = new LinkedHashSet<>();
        walkYaml(node, "", diagnostics, unknownItems, unknownTags);
        return unknownItems.size() + unknownTags.size();
    }

    public static int check(Map<String, Object> json, List<Diagnostic> diagnostics) {
        return check(json, new SourceSpan(java.nio.file.Path.of("<inline>"), 1, 1, 1, 1), diagnostics);
    }


    private static void walkYaml(YamlNode node, String key, List<Diagnostic> diagnostics,
                                 Set<String> unknownItems, Set<String> unknownTags) {
        walkYaml(node, key, "", diagnostics, unknownItems, unknownTags);
    }

    private static void walkYaml(YamlNode node, String key, String parent,
                                 List<Diagnostic> diagnostics, Set<String> unknownItems,
                                 Set<String> unknownTags) {
        if (node instanceof YamlScalar scalar) {
            if (scalar.value() instanceof String text) {
                checkScalar(key, parent, text, scalar.span(), diagnostics, unknownItems, unknownTags);
            }
            return;
        }
        if (node instanceof YamlSeq seq) {
            for (YamlNode item : seq.items()) {
                walkYaml(item, key, parent, diagnostics, unknownItems, unknownTags);
            }
            return;
        }
        if (node instanceof YamlMap map) {
            boolean symbols = "key".equals(key);
            for (YamlEntry entry : map.entries()) {
                String childKey = symbols ? "item" : entry.key();
                walkYaml(entry.value(), childKey, key, diagnostics, unknownItems, unknownTags);
            }
        }
    }

    private static void checkScalar(String key, String parent, String text, SourceSpan span,
                                    List<Diagnostic> diagnostics, Set<String> unknownItems,
                                    Set<String> unknownTags) {
        boolean itemSlot = ITEM_KEYS.contains(key)
                || "key".equals(parent)
                || ("id".equals(key) && RESULT_KEYS.contains(parent));
        if (!itemSlot && !TAG_KEYS.contains(key)) {
            return;
        }
        if (text.startsWith("#")) {
            checkTag(text.substring(1), span, diagnostics, unknownTags);
            return;
        }
        if (!looksLikeId(text)) {
            return;
        }
        if (TAG_KEYS.contains(key)) {
            checkTag(text, span, diagnostics, unknownTags);
        } else {
            checkItem(text, span, diagnostics, unknownItems);
        }
    }


    private static void walk(Object value, SourceSpan span, List<Diagnostic> diagnostics,
                             Set<String> unknownItems, Set<String> unknownTags) {
        if (value instanceof Map<?, ?> map) {
            map.forEach((key, child) -> {
                String name = String.valueOf(key);
                if (child instanceof String text) {
                    if (TAG_KEYS.contains(name)) {
                        checkTag(text, span, diagnostics, unknownTags);
                    } else if (ITEM_KEYS.contains(name)) {
                        if (text.startsWith("#")) {
                            checkTag(text.substring(1), span, diagnostics, unknownTags);
                        } else {
                            checkItem(text, span, diagnostics, unknownItems);
                        }
                    }
                    return;
                }
                if (child instanceof List<?> list) {
                    for (Object item : list) {
                        if (item instanceof String text && !text.contains("/")) {
                            if (text.startsWith("#")) {
                                checkTag(text.substring(1), span, diagnostics, unknownTags);
                            } else if (ITEM_KEYS.contains(name) || "key".equals(name)) {
                                checkItem(text, span, diagnostics, unknownItems);
                            }
                        } else {
                            walk(item, span, diagnostics, unknownItems, unknownTags);
                        }
                    }
                    return;
                }
                walk(child, span, diagnostics, unknownItems, unknownTags);
            });
            return;
        }
        if (value instanceof List<?> list) {
            list.forEach(item -> walk(item, span, diagnostics, unknownItems, unknownTags));
        }
    }

    private static void checkItem(String id, SourceSpan span, List<Diagnostic> diagnostics,
                                  Set<String> unknown) {
        if (!looksLikeId(id) || unknown.contains(id)) {
            return;
        }
        RegistrySnapshot snapshot = RegistrySnapshot.INSTANCE;
        if (snapshot.hasItem(id) || snapshot.hasBlock(id) || DeclaredIds.INSTANCE.knownItem(id)) {
            return;
        }
        unknown.add(id);
        diagnostics.add(Diagnostic.warning("UY040", span,
                        "物品 `" + id + "` 不在注册表快照里")
                .withHint("快照来自上一次服务端启动：脚本里刚声明的物品、刚装的模组要重启后才会出现；"
                        + "否则多半是拼写错误"));
    }

    private static void checkTag(String id, SourceSpan span, List<Diagnostic> diagnostics,
                                 Set<String> unknown) {
        if (!looksLikeId(id) || unknown.contains(id)) {
            return;
        }
        RegistrySnapshot snapshot = RegistrySnapshot.INSTANCE;
        if (snapshot.hasItemTag(id) || snapshot.hasBlockTag(id) || DeclaredIds.INSTANCE.knownTag(id)) {
            return;
        }
        unknown.add(id);
        diagnostics.add(Diagnostic.warning("UY041", span,
                        "标签 `" + id + "` 不在注册表快照里")
                .withHint("快照来自上一次服务端启动：脚本里刚声明的标签、刚装的模组要重启后才会出现；"
                        + "否则检查标签名"));
    }

    private static boolean looksLikeId(String text) {
        return text.indexOf(':') > 0 && text.indexOf(' ') < 0;
    }
}
