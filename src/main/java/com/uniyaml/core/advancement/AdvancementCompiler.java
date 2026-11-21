package com.uniyaml.core.advancement;

import com.uniyaml.core.McVersion;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import com.uniyaml.core.Diagnostic;
import com.uniyaml.core.JsonWriter;
import com.uniyaml.core.RawJson;
import com.uniyaml.core.SourceSpan;
import com.uniyaml.core.YamlEntry;
import com.uniyaml.core.YamlMap;
import com.uniyaml.core.YamlNode;
import com.uniyaml.core.YamlScalar;
import com.uniyaml.core.YamlSeq;

/**
 * {@code advancement:} 指令：几行 YAML 写一个进度/成就。
 *
 * <pre>
 * advancement:
 *   uniyaml:root:
 *     title: 红宝石
 *     description: 获得一颗红宝石
 *     icon: uniyaml:ruby
 *     frame: task
 *     criteria:
 *       has_ruby:
 *         trigger: minecraft:inventory_changed
 *         conditions: {items: [{items: "uniyaml:ruby"}]}
 *     rewards: {experience: 10}
 * </pre>
 */
public final class AdvancementCompiler {

    private static final Pattern ID = Pattern.compile("^[a-z0-9_.-]+:[a-z0-9_./-]+$");
    private static final Set<String> FIELDS = Set.of(
            "title", "description", "icon", "background", "frame", "show_toast",
            "announce_to_chat", "hidden", "parent", "criteria", "requirements", "rewards");
    private static final Set<String> REWARDS = Set.of("experience", "loot", "recipes", "function");

    public record Advancement(String id, String path, String json, SourceSpan span) {
    }

    private AdvancementCompiler() {
    }

    public static List<Advancement> compile(YamlMap node, List<Diagnostic> diagnostics) {
        List<Advancement> result = new ArrayList<>();
        for (YamlEntry entry : node.entries()) {
            Advancement advancement = one(entry, diagnostics);
            if (advancement != null) {
                result.add(advancement);
            }
        }
        return result;
    }

    private static Advancement one(YamlEntry entry, List<Diagnostic> diagnostics) {
        String id = entry.key();
        if (!ID.matcher(id).matches()) {
            diagnostics.add(Diagnostic.error("UY100", entry.keySpan(),
                    "进度 id `" + id + "` 不合法（应为 namespace:path）"));
            return null;
        }
        if (!(entry.value() instanceof YamlMap body)) {
            diagnostics.add(Diagnostic.error("UY101", entry.value().span(),
                    "进度 `" + id + "` 期望映射"));
            return null;
        }
        for (YamlEntry field : body.entries()) {
            if (!FIELDS.contains(field.key())) {
                diagnostics.add(Diagnostic.error("UY002", field.keySpan(),
                                "进度 `" + id + "` 没有字段 `" + field.key() + "`")
                        .withHint("可用: " + String.join(", ", FIELDS)));
                return null;
            }
        }
        String title = stringOf(body.entry("title").orElse(null));
        if (title == null || title.isBlank()) {
            diagnostics.add(Diagnostic.error("UY100", body.span(),
                    "进度 `" + id + "` 缺少 `title`"));
            return null;
        }
        String icon = stringOf(body.entry("icon").orElse(null));
        if (icon == null || !ID.matcher(icon).matches()) {
            diagnostics.add(Diagnostic.error("UY100", body.span(),
                    "进度 `" + id + "` 缺少合法的 `icon`（物品 id）"));
            return null;
        }
        YamlEntry criteriaEntry = body.entry("criteria").orElse(null);
        if (criteriaEntry == null || !(criteriaEntry.value() instanceof YamlMap criteria)
                || criteria.entries().isEmpty()) {
            diagnostics.add(Diagnostic.error("UY102", body.span(),
                            "进度 `" + id + "` 缺少非空的 `criteria`")
                    .withHint("每个条件形如：\n  has_ruby:\n    trigger: minecraft:inventory_changed"));
            return null;
        }

        Map<String, Object> json = new LinkedHashMap<>();
        Map<String, Object> display = new LinkedHashMap<>();
        display.put("icon", Map.of(McVersion.current().stackKey(), icon));
        display.put("title", Map.of("text", title));
        String description = stringOf(body.entry("description").orElse(null));
        display.put("description", Map.of("text", description == null ? "" : description));
        String frame = stringOf(body.entry("frame").orElse(null));
        if (frame != null) {
            display.put("frame", frame);
        }
        String background = stringOf(body.entry("background").orElse(null));
        if (background != null) {
            display.put("background", background);
        }
        putBool(display, "show_toast", body.entry("show_toast").orElse(null));
        putBool(display, "announce_to_chat", body.entry("announce_to_chat").orElse(null));
        putBool(display, "hidden", body.entry("hidden").orElse(null));
        json.put("display", display);

        String parent = stringOf(body.entry("parent").orElse(null));
        if (parent != null) {
            if (!ID.matcher(parent).matches()) {
                diagnostics.add(Diagnostic.error("UY100", body.entry("parent").get().value().span(),
                        "`parent` 必须是进度 id"));
                return null;
            }
            json.put("parent", parent);
            if (com.uniyaml.core.registry.UniverseSnapshot.INSTANCE.loaded()
                    && !com.uniyaml.core.registry.UniverseSnapshot.INSTANCE
                            .has("advancement", parent)) {
                diagnostics.add(Diagnostic.warning("UY093", body.entry("parent").get().value().span(),
                                "父进度 `" + parent + "` 不在启动快照里")
                        .withHint("确认进度 id，或启动一次服务端刷新 universe.json"));
            }
        }

        Map<String, Object> criteriaJson = new LinkedHashMap<>();
        for (YamlEntry criterion : criteria.entries()) {
            if (!(criterion.value() instanceof YamlMap criterionMap)) {
                diagnostics.add(Diagnostic.error("UY102", criterion.value().span(),
                        "criteria `" + criterion.key() + "` 期望映射"));
                return null;
            }
            String trigger = stringOf(criterionMap.entry("trigger").orElse(null));
            if (trigger == null || !ID.matcher(trigger).matches()) {
                diagnostics.add(Diagnostic.error("UY102", criterion.value().span(),
                        "criteria `" + criterion.key() + "` 缺少合法 `trigger`"));
                return null;
            }
            RawJson.Result raw = RawJson.tree(criterion.value(), diagnostics);
            if (!raw.ok() || !(raw.value() instanceof Map<?, ?> map)) {
                return null;
            }
            criteriaJson.put(criterion.key(), map);
        }
        json.put("criteria", criteriaJson);

        YamlEntry requirements = body.entry("requirements").orElse(null);
        if (requirements != null) {
            RawJson.Result raw = RawJson.tree(requirements.value(), diagnostics);
            if (!raw.ok()) {
                return null;
            }
            json.put("requirements", raw.value());
        }

        YamlEntry rewards = body.entry("rewards").orElse(null);
        if (rewards != null) {
            if (!(rewards.value() instanceof YamlMap rewardMap)) {
                diagnostics.add(Diagnostic.error("UY103", rewards.value().span(),
                        "`rewards` 期望映射"));
                return null;
            }
            Map<String, Object> rewardJson = new LinkedHashMap<>();
            for (YamlEntry field : rewardMap.entries()) {
                if (!REWARDS.contains(field.key())) {
                    diagnostics.add(Diagnostic.error("UY002", field.keySpan(),
                                    "`rewards` 没有字段 `" + field.key() + "`")
                            .withHint("可用: " + String.join(", ", REWARDS)));
                    return null;
                }
                if (field.key().equals("experience")) {
                    if (!(field.value() instanceof YamlScalar scalar)
                            || !(scalar.value() instanceof Number number)) {
                        diagnostics.add(Diagnostic.error("UY103", field.value().span(),
                                "`experience` 必须是数字"));
                        return null;
                    }
                    rewardJson.put("experience", number.intValue());
                } else if (field.key().equals("function")) {
                    String function = stringOf(field.value());
                    if (function == null || !ID.matcher(function).matches()) {
                        diagnostics.add(Diagnostic.error("UY103", field.value().span(),
                                "`function` 必须是函数 id"));
                        return null;
                    }
                    rewardJson.put("function", function);
                    if (com.uniyaml.core.registry.UniverseSnapshot.INSTANCE.loaded()
                            && !com.uniyaml.core.registry.UniverseSnapshot.INSTANCE
                                    .has("function", function)) {
                        diagnostics.add(Diagnostic.warning("UY093", field.value().span(),
                                        "函数 `" + function + "` 不在启动快照里")
                                .withHint("确认函数路径，或启动一次服务端刷新 universe.json"));
                    }
                } else {
                    List<Object> values = new ArrayList<>();
                    if (field.value() instanceof YamlSeq seq) {
                        for (YamlNode item : seq.items()) {
                            String value = stringOf(item);
                            if (value == null || !ID.matcher(value).matches()) {
                                diagnostics.add(Diagnostic.error("UY103", item.span(),
                                        "`" + field.key() + "` 的每一项必须是 id"));
                                return null;
                            }
                            values.add(value);
                            if (com.uniyaml.core.registry.UniverseSnapshot.INSTANCE.loaded()
                                    && field.key().equals("loot")
                                    && com.uniyaml.core.registry.UniverseSnapshot.INSTANCE
                                            .lootTable(value) == null) {
                                diagnostics.add(Diagnostic.warning("UY093", item.span(),
                                                "战利品表 `" + value + "` 不在启动快照里")
                                        .withHint("启动一次服务端刷新 universe.json"));
                            }
                        }
                    } else {
                        diagnostics.add(Diagnostic.error("UY103", field.value().span(),
                                "`" + field.key() + "` 期望列表"));
                        return null;
                    }
                    rewardJson.put(field.key(), values);
                }
            }
            json.put("rewards", rewardJson);
        }

        int colon = id.indexOf(':');
        String path = McVersion.current().dataPath(
                id.substring(0, colon), "advancement", id.substring(colon + 1));
        return new Advancement(id, path, JsonWriter.write(json), entry.keySpan());
    }

    private static void putBool(Map<String, Object> map, String key, YamlEntry entry) {
        if (entry != null && entry.value() instanceof YamlScalar scalar
                && scalar.value() instanceof Boolean value) {
            map.put(key, value);
        }
    }

    private static String stringOf(YamlEntry entry) {
        return entry != null && entry.value() instanceof YamlScalar scalar
                && scalar.value() instanceof String text ? text : null;
    }

    private static String stringOf(YamlNode node) {
        return node instanceof YamlScalar scalar && scalar.value() instanceof String text ? text : null;
    }
}
