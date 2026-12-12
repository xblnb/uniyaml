package com.uniyaml.core.content;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

import com.uniyaml.core.Diagnostic;
import com.uniyaml.core.Docs;
import com.uniyaml.core.Suggestions;
import com.uniyaml.core.YamlEntry;
import com.uniyaml.core.YamlMap;
import com.uniyaml.core.YamlNode;
import com.uniyaml.core.YamlScalar;

/**
 * Parses {@code items_patch:}, the data-side equivalent of KubeJS' {@code ItemEvents.modification}.
 *
 * <p>A patch is a set of data-component overrides for one item id, or for every item in a tag
 * ({@code "#c:tools/swords"}). Later entries win, so a pack can patch a whole tag and then fix up
 * one item.
 */
public final class ItemPatchCollector {

    private static final Pattern ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");
    private static final Set<String> FIELDS = Set.of(
            "max_stack_size", "max_damage", "rarity", "fire_resistant", "glint", "food");
    private static final Set<String> FOOD_FIELDS = Set.of(
            "nutrition", "saturation", "always_edible", "fast_to_eat");
    private static final List<String> RARITIES = List.of("common", "uncommon", "rare", "epic");

    private ItemPatchCollector() {
    }

    public static Map<String, ItemPatch> collect(YamlMap node, List<Diagnostic> diagnostics) {
        Map<String, ItemPatch> patches = new LinkedHashMap<>();
        for (YamlEntry entry : node.entries()) {
            String key = entry.key();
            boolean tag = key.startsWith("#");
            String id = tag ? key.substring(1) : key;
            if (!ID.matcher(id).matches()) {
                diagnostics.add(Diagnostic.error("UY150", entry.keySpan(),
                                Docs.fmt("`items_patch` 的键不是合法的物品 id：", "`items_patch` key is not an item id: ")
                                        + key)
                        .withHint(Docs.fmt("写成 minecraft:iron_sword，或 #c:tools/swords 这样的标签",
                                "Write minecraft:iron_sword, or a tag such as #c:tools/swords")));
                continue;
            }
            if (!(entry.value() instanceof YamlMap body)) {
                diagnostics.add(Diagnostic.error("UY004", entry.value().span(),
                        Docs.fmt("物品补丁 `", "Item patch `") + key
                                + Docs.fmt("` 期望映射（max_stack_size / max_damage / rarity / ...）",
                                "` expects a mapping (max_stack_size / max_damage / rarity / ...)")));
                continue;
            }
            ItemPatch patch = parse(id, tag, body, diagnostics);
            if (patch == null) {
                continue;
            }
            if (patch.isEmpty()) {
                diagnostics.add(Diagnostic.warning("UY151", body.span(),
                        Docs.fmt("物品补丁 `", "Item patch `") + key
                                + Docs.fmt("` 没有写任何字段，什么也不会改变", "` sets nothing, so nothing changes")));
                continue;
            }
            patches.put(key, patch);
        }
        return patches;
    }

    private static ItemPatch parse(String id, boolean tag, YamlMap body,
                                   List<Diagnostic> diagnostics) {
        for (YamlEntry entry : body.entries()) {
            if (FIELDS.contains(entry.key())) {
                continue;
            }
            StringBuilder hint = new StringBuilder(Docs.fmt("可用字段: ", "Available fields: "))
                    .append(String.join(", ", FIELDS.stream().sorted().toList()));
            Optional<String> suggestion = Suggestions.closest(entry.key(), FIELDS);
            if (suggestion.isPresent()) {
                hint.insert(0, Docs.fmt("你是不是想写 `", "Did you mean `") + suggestion.get()
                        + Docs.fmt("`？\n", "`?\n"));
            }
            diagnostics.add(Diagnostic.error("UY002", entry.keySpan(),
                    Docs.fmt("物品补丁 `", "Item patch `") + id + Docs.fmt("` 没有字段 `", "` has no field `")
                            + entry.key() + "`").withHint(hint.toString()));
        }

        Integer maxStackSize = integer(body, "max_stack_size", 1, 99, diagnostics);
        Integer maxDamage = integer(body, "max_damage", 1, 1_000_000, diagnostics);
        String rarity = string(body, "rarity", diagnostics);
        if (rarity != null && !RARITIES.contains(rarity.toLowerCase(Locale.ROOT))) {
            diagnostics.add(Diagnostic.error("UY151", body.span(),
                            Docs.fmt("`rarity` 只能是 ", "`rarity` must be one of ") + String.join(" / ", RARITIES))
                    .withHint(Docs.fmt("现在是 `", "Got `") + rarity + "`"));
            rarity = null;
        }
        Boolean fireResistant = bool(body, "fire_resistant", diagnostics);
        Boolean glint = bool(body, "glint", diagnostics);
        ItemPatch.Food food = food(body, diagnostics);

        return new ItemPatch(id, tag, maxStackSize, maxDamage,
                rarity == null ? null : rarity.toLowerCase(Locale.ROOT),
                fireResistant, glint, food, body.span());
    }

    private static ItemPatch.Food food(YamlMap body, List<Diagnostic> diagnostics) {
        YamlEntry entry = body.entry("food").orElse(null);
        if (entry == null) {
            return null;
        }
        if (!(entry.value() instanceof YamlMap map)) {
            diagnostics.add(Diagnostic.error("UY004", entry.value().span(),
                    Docs.fmt("`food` 期望映射（nutrition / saturation / always_edible / fast_to_eat）",
                            "`food` expects a mapping (nutrition / saturation / always_edible / fast_to_eat)")));
            return null;
        }
        for (YamlEntry field : map.entries()) {
            if (!FOOD_FIELDS.contains(field.key())) {
                diagnostics.add(Diagnostic.error("UY002", field.keySpan(),
                                Docs.fmt("`food` 没有字段 `", "`food` has no field `") + field.key() + "`")
                        .withHint(Docs.fmt("可用字段: ", "Available fields: ")
                                + String.join(", ", FOOD_FIELDS.stream().sorted().toList())));
            }
        }
        Integer nutrition = integer(map, "nutrition", 0, 20, diagnostics);
        Integer saturation = integer(map, "saturation", 0, 20, diagnostics);
        Boolean alwaysEdible = bool(map, "always_edible", diagnostics);
        Boolean fastToEat = bool(map, "fast_to_eat", diagnostics);
        return new ItemPatch.Food(nutrition == null ? 4 : nutrition,
                saturation == null ? 0.6f : saturation,
                Boolean.TRUE.equals(alwaysEdible), Boolean.TRUE.equals(fastToEat));
    }

    private static Integer integer(YamlMap body, String key, int min, int max,
                                   List<Diagnostic> diagnostics) {
        YamlEntry entry = body.entry(key).orElse(null);
        if (entry == null) {
            return null;
        }
        if (!(entry.value() instanceof YamlScalar scalar && scalar.value() instanceof Number number)) {
            diagnostics.add(Diagnostic.error("UY004", entry.value().span(),
                    Docs.fmt("`", "`") + key + Docs.fmt("` 期望整数", "` expects an integer")));
            return null;
        }
        int value = number.intValue();
        if (value < min || value > max) {
            diagnostics.add(Diagnostic.error("UY151", entry.value().span(),
                    Docs.fmt("`", "`") + key + Docs.fmt("` 必须在 ", "` must be within ")
                            + min + ".." + max + Docs.fmt(" 之间，现在是 ", ", got ") + value));
            return null;
        }
        return value;
    }

    private static String string(YamlMap body, String key, List<Diagnostic> diagnostics) {
        YamlEntry entry = body.entry(key).orElse(null);
        if (entry == null) {
            return null;
        }
        if (entry.value() instanceof YamlScalar scalar && scalar.value() instanceof String text) {
            return text;
        }
        diagnostics.add(Diagnostic.error("UY004", entry.value().span(),
                Docs.fmt("`", "`") + key + Docs.fmt("` 期望字符串", "` expects a string")));
        return null;
    }

    private static Boolean bool(YamlMap body, String key, List<Diagnostic> diagnostics) {
        YamlEntry entry = body.entry(key).orElse(null);
        if (entry == null) {
            return null;
        }
        if (entry.value() instanceof YamlScalar scalar && scalar.value() instanceof Boolean value) {
            return value;
        }
        diagnostics.add(Diagnostic.error("UY004", entry.value().span(),
                Docs.fmt("`", "`") + key + Docs.fmt("` 期望 true 或 false", "` expects true or false")));
        return null;
    }

    /** All patches as one list, in file order (the runtime applies them in this order). */
    public static List<ItemPatch> flatten(Map<String, ItemPatch> patches) {
        return new ArrayList<>(patches.values());
    }
}
