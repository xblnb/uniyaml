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

/**
 * 引用完整性检查：配方里引用的物品/标签是否真实存在。
 *
 * <p>只在加载了注册表快照时启用。两条防误报规则：</p>
 * <ul>
 *   <li>脚本里<b>声明</b>的 items / blocks / tags 也算已知（{@link DeclaredIds}）——
 *       否则"自己声明、自己引用"会被当成拼错；</li>
 *   <li>{@code "#tag"} 形式按标签检查，不会当成物品 id。</li>
 * </ul>
 *
 * <p>位置精确到具体那个<b>值</b>（YAML 节点），不是整条配方——和拼写检查一样把红线下在词上。</p>
 */
public final class ReferenceChecker {

    private static final Set<String> TAG_KEYS = Set.of("tag");
    private static final Set<String> ITEM_KEYS = Set.of("item", "result", "results", "from", "to", "ingredients",
            "ingredient", "input", "output", "outputs", "base", "addition", "template");
    /** 这些键下面的 {@code id:} 是物品 id（1.21 的 result 写法）。 */
    private static final Set<String> RESULT_KEYS = Set.of("result", "results", "output", "outputs");

    private ReferenceChecker() {
    }

    /** 数据包原样 JSON 的入口（位置只能给到整个文件/条目）。 */
    public static int check(Map<String, Object> json, SourceSpan span, List<Diagnostic> diagnostics) {
        if (!RegistrySnapshot.INSTANCE.loaded()) {
            return 0;
        }
        Set<String> unknownItems = new LinkedHashSet<>();
        Set<String> unknownTags = new LinkedHashSet<>();
        walk(json, span, diagnostics, unknownItems, unknownTags);
        return unknownItems.size() + unknownTags.size();
    }

    /** 配方 YAML 的入口：每个标量带着自己的行列位置。 */
    public static int check(YamlNode node, List<Diagnostic> diagnostics) {
        if (!RegistrySnapshot.INSTANCE.loaded()) {
            return 0;
        }
        Set<String> unknownItems = new LinkedHashSet<>();
        Set<String> unknownTags = new LinkedHashSet<>();
        walkYaml(node, "", diagnostics, unknownItems, unknownTags);
        return unknownItems.size() + unknownTags.size();
    }

    /** @return 发现的未知引用数量 */
    public static int check(Map<String, Object> json, List<Diagnostic> diagnostics) {
        return check(json, new SourceSpan(java.nio.file.Path.of("<inline>"), 1, 1, 1, 1), diagnostics);
    }

    // ---------------------------------------------------------------- YAML 版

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
                // key: {R: minecraft:ruby} 里的 R 是符号，值才是物品
                String childKey = symbols ? "item" : entry.key();
                walkYaml(entry.value(), childKey, key, diagnostics, unknownItems, unknownTags);
            }
        }
    }

    private static void checkScalar(String key, String parent, String text, SourceSpan span,
                                    List<Diagnostic> diagnostics, Set<String> unknownItems,
                                    Set<String> unknownTags) {
        // 数组里直接写字符串时，按"物品 id"理解（ingredients: [minecraft:stone]）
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

    // ---------------------------------------------------------------- JSON 版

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
