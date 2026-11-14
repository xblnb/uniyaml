package com.uniyaml.core.recipe;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.uniyaml.core.Diagnostic;
import com.uniyaml.core.SourceSpan;
import com.uniyaml.core.registry.RegistrySnapshot;

/**
 * 引用完整性检查：配方里引用的物品/标签是否真实存在。
 *
 * <p>只在加载了注册表快照时启用。规则刻意保守——只检查语义明确的键
 * （{@code item}/{@code tag}/{@code result(s)}/{@code ingredients}/{@code input}/{@code output}），
 * 避免把 {@code type}、维度 id 之类误判成物品。</p>
 */
public final class ReferenceChecker {

    private static final Set<String> TAG_KEYS = Set.of("tag");
    private static final Set<String> ITEM_KEYS = Set.of("item", "result", "results", "ingredients",
            "ingredient", "input", "output", "outputs", "base", "addition", "template");

    private ReferenceChecker() {
    }

    /** @return 发现的未知引用数量 */
    public static int check(Map<String, Object> json, SourceSpan span, List<Diagnostic> diagnostics) {
        if (!RegistrySnapshot.INSTANCE.loaded()) {
            return 0;
        }
        Set<String> unknownItems = new LinkedHashSet<>();
        Set<String> unknownTags = new LinkedHashSet<>();
        walk(json, span, diagnostics, unknownItems, unknownTags);
        return unknownItems.size() + unknownTags.size();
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
                        checkItem(text, span, diagnostics, unknownItems);
                    }
                    return;
                }
                if (child instanceof List<?> list) {
                    for (Object item : list) {
                        // 列表里直接写字符串时，按"物品 id"理解（ingredients: [minecraft:stone]）
                        if (item instanceof String text && !text.contains("/")) {
                            if (ITEM_KEYS.contains(name) || "key".equals(name)) {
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
        if (!snapshot.hasItem(id) && !snapshot.hasBlock(id)) {
            unknown.add(id);
            diagnostics.add(Diagnostic.warning("UY040", span,
                            "物品 `" + id + "` 不在注册表快照里")
                    .withHint("可能是拼写错误，或该模组未安装；快照更新：启动一次服务端"));
        }
    }

    private static void checkTag(String id, SourceSpan span, List<Diagnostic> diagnostics,
                                 Set<String> unknown) {
        if (!looksLikeId(id) || unknown.contains(id)) {
            return;
        }
        RegistrySnapshot snapshot = RegistrySnapshot.INSTANCE;
        if (!snapshot.hasItemTag(id) && !snapshot.hasBlockTag(id)) {
            unknown.add(id);
            diagnostics.add(Diagnostic.warning("UY041", span,
                            "标签 `" + id + "` 不在注册表快照里")
                    .withHint("检查标签名，或确认该模组已安装；快照更新：启动一次服务端"));
        }
    }

    private static boolean looksLikeId(String text) {
        return text.indexOf(':') > 0 && text.indexOf(' ') < 0;
    }
}
