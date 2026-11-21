package com.uniyaml.core.loot;

import com.uniyaml.core.McVersion;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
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
 * {@code loot:} 指令：用几行 YAML 描述战利品表，编译成标准数据包 JSON。
 *
 * <pre>
 * loot:
 *   uniyaml:ruby_ore:            # 不带 `/`：方块掉落，写到 loot_table/blocks/ruby_ore.json
 *     drops:
 *       - item: uniyaml:ruby
 *         count: 1..3
 *         fortune: true
 *   minecraft:chests/simple_dungeon:   # 带 `/`：直接按战利品表路径写
 *     table: {...}                      # 完整表原样透传
 * </pre>
 *
 * <p>设计取舍：</p>
 * <ul>
 *   <li>简写只覆盖"最常见的方块掉落"，复杂表用 {@code table:} 原样写，不需要先用
 *       {@code datapack:} 再抄一遍路径；</li>
 *   <li>{@code drops} 里每一项是<b>独立</b>的一池（各自 rolls=1）；要"多选一"请用
 *       {@code table:} 写 weights；</li>
 *   <li>字段名、默认值都对齐 1.21.1 原版数据包的写法（silk_touch 的
 *       {@code match_tool} 断言、{@code explosion_decay} 函数等）。</li>
 * </ul>
 */
public final class LootCompiler {

    private static final Pattern ID = com.uniyaml.core.ResourceId.PATTERN;
    private static final Pattern RANGE = Pattern.compile("^(\\d+)\\.\\.(\\d+)$");

    private static final Set<String> TABLE_FIELDS = Set.of("drops", "table", "type", "random_sequence");
    private static final Set<String> DROP_FIELDS = Set.of(
            "item", "tag", "count", "chance", "weight", "fortune", "smelt", "expand",
            "silk_touch_only", "no_silk_touch", "explosion_decay", "conditions");

    private LootCompiler() {
    }

    /** 编译结果：新建的表 + 对已有表的全局修饰（NeoForge GLM）。 */
    public record Compiled(List<LootTable> tables, List<LootModifier> modifiers) {
    }

    public record LootModifier(String path, String json, String entryId) {
    }

    public static Compiled compile(YamlMap node, List<Diagnostic> diagnostics) {
        List<LootTable> tables = new ArrayList<>();
        List<LootModifier> modifiers = new ArrayList<>();
        for (YamlEntry entry : node.entries()) {
            if (entry.key().equals("modify")) {
                modify(entry, tables, modifiers, diagnostics);
                continue;
            }
            LootTable table = one(entry, diagnostics);
            if (table != null) {
                tables.add(table);
            }
        }
        return new Compiled(List.copyOf(tables), List.copyOf(modifiers));
    }

    /** 在已有战利品表上追加掉落（NeoForge 全局战利品修饰 + 子表）。 */
    private static void modify(YamlEntry entry, List<LootTable> tables,
                               List<LootModifier> modifiers, List<Diagnostic> diagnostics) {
        if (!(entry.value() instanceof YamlMap targets)) {
            diagnostics.add(Diagnostic.error("UY071", entry.value().span(),
                    "`loot.modify` 期望映射（目标表 id -> drops）"));
            return;
        }
        int index = 0;
        for (YamlEntry target : targets.entries()) {
            if (!ID.matcher(target.key()).matches()) {
                diagnostics.add(Diagnostic.error("UY070", target.keySpan(),
                        "目标战利品表 id `" + target.key() + "` 不合法"));
                continue;
            }
            if (!(target.value() instanceof YamlMap body)) {
                diagnostics.add(Diagnostic.error("UY071", target.value().span(),
                        "`loot.modify` 的每一项期望映射（drops: [...]）"));
                continue;
            }
            boolean structural = false;
            boolean fieldsOk = true;
            for (YamlEntry field : body.entries()) {
                if (!Set.of("drops", "remove", "replace", "rolls").contains(field.key())) {
                    fieldsOk = false;
                    diagnostics.add(Diagnostic.error("UY002", field.keySpan(),
                                    "`loot.modify` 没有字段 `" + field.key() + "`")
                            .withHint("可用: drops, remove, replace, rolls"));
                }
                if (!field.key().equals("drops")) {
                    structural = true;
                }
            }
            if (!fieldsOk) {
                continue;
            }
            if (structural) {
                structuralModify(target, body, tables, diagnostics);
                continue;
            }
            YamlEntry dropsEntry = body.entry("drops").orElse(null);
            if (dropsEntry == null || !(dropsEntry.value() instanceof YamlSeq seq)
                    || seq.items().isEmpty()) {
                diagnostics.add(Diagnostic.error("UY071", target.value().span(),
                        "`loot.modify` 需要非空的 `drops`"));
                continue;
            }
            List<Object> pools = new ArrayList<>();
            boolean ok = true;
            for (YamlNode item : seq.items()) {
                Map<String, Object> pool = pool(item, paramSetFor(target.key()), diagnostics);
                if (pool == null) {
                    ok = false;
                } else {
                    pools.add(pool);
                }
            }
            if (!ok) {
                continue;
            }
            index++;
            String slug = target.key().replace(':', '_').replace('/', '_') + "_" + index;
            String subTableId = "uniyaml:modify/" + slug;
            Map<String, Object> table = new LinkedHashMap<>();
            // 1.21 没有 minecraft:generic 这个 param set；类型必须跟目标表一致，
            // 否则整张子表加载失败，GLM 里的引用又变成 "Unknown registry key"
            table.put("type", paramSetFor(target.key()));
            table.put("pools", pools);
            table.put("random_sequence", subTableId);
            tables.add(new LootTable(subTableId,
                    "data/uniyaml/loot_table/modify/" + slug + ".json",
                    JsonWriter.write(table), target.keySpan()));

            Map<String, Object> condition = new LinkedHashMap<>();
            condition.put("condition", "neoforge:loot_table_id");
            condition.put("loot_table_id", target.key());
            Map<String, Object> glm = new LinkedHashMap<>();
            glm.put("type", "neoforge:add_table");
            glm.put("conditions", List.of(condition));
            glm.put("table", subTableId);
            modifiers.add(new LootModifier(
                    "data/uniyaml/loot_modifiers/" + slug + ".json",
                    JsonWriter.write(glm), "uniyaml:" + slug));
        }
    }

    /** 战利品表类型（LootContextParamSets）跟着目标表走。 */
    private static String paramSetFor(String tableId) {
        int colon = tableId.indexOf(':');
        String path = colon >= 0 ? tableId.substring(colon + 1) : tableId;
        if (path.startsWith("blocks/")) {
            return "minecraft:block";
        }
        if (path.startsWith("chests/")) {
            return "minecraft:chest";
        }
        if (path.startsWith("entities/") || path.startsWith("entity/")) {
            return "minecraft:entity";
        }
        if (path.startsWith("gameplay/fishing")) {
            return "minecraft:fishing";
        }
        if (path.startsWith("archaeology/")) {
            return "minecraft:archaeology";
        }
        if (path.startsWith("gameplay/hero_of_the_village")) {
            return "minecraft:gift";
        }
        if (path.startsWith("gameplay/")) {
            return "minecraft:entity";
        }
        return "minecraft:empty";
    }

    /** 在原始表上删/换/改 rolls，再整表替换。 */
    private static void structuralModify(YamlEntry target, YamlMap body,
                                         List<LootTable> tables,
                                         List<Diagnostic> diagnostics) {
        String original = com.uniyaml.core.registry.UniverseSnapshot.INSTANCE
                .lootTable(target.key());
        if (original == null) {
            diagnostics.add(Diagnostic.error("UY094", target.keySpan(),
                            "universe.json 里没有战利品表 `" + target.key() + "`，无法修改原表")
                    .withHint("先启动一次服务端导出 universe.json；没有原表时只能用 drops 追加"));
            return;
        }
        Object parsed = com.uniyaml.core.contract.ContractValidator.read(original);
        if (!(parsed instanceof Map<?, ?> rawTable)) {
            diagnostics.add(Diagnostic.error("UY094", target.keySpan(),
                    "universe.json 里的战利品表 `" + target.key() + "` 不是合法 JSON"));
            return;
        }
        Map<String, Object> table = new LinkedHashMap<>();
        rawTable.forEach((key, value) -> table.put(String.valueOf(key), value));
        List<Object> pools = new ArrayList<>();
        if (table.get("pools") instanceof List<?> list) {
            pools.addAll(list);
        }
        table.put("pools", pools);

        Set<String> remove = parseRemove(body, diagnostics);
        if (remove == null) {
            return;
        }
        Map<String, String> replace = parseReplace(body, diagnostics);
        if (replace == null) {
            return;
        }
        boolean rollsSet = body.entry("rolls").isPresent();
        Object rolls = rollsSet ? parseRolls(body.entry("rolls").get().value(), diagnostics) : null;
        if (rollsSet && rolls == null) {
            return;
        }

        int[] changed = {0};
        for (Object poolNode : pools) {
            if (!(poolNode instanceof Map<?, ?> rawPool)) {
                continue;
            }
            @SuppressWarnings("unchecked")
            Map<String, Object> pool = (Map<String, Object>) rawPool;
            if (rollsSet) {
                pool.put("rolls", rolls);
            }
            if (pool.get("entries") instanceof List<?> entries) {
                List<Object> mutable = new ArrayList<>(entries);
                mutable.removeIf(entry -> mutateEntry(entry, remove, replace, changed));
                pool.put("entries", mutable);
            }
        }

        YamlEntry drops = body.entry("drops").orElse(null);
        if (drops != null) {
            if (!(drops.value() instanceof YamlSeq seq)) {
                diagnostics.add(Diagnostic.error("UY071", drops.value().span(),
                        "`drops` 必须是列表"));
                return;
            }
            for (YamlNode item : seq.items()) {
                Map<String, Object> pool = pool(item, paramSetFor(target.key()), diagnostics);
                if (pool == null) {
                    return;
                }
                pools.add(pool);
            }
        }

        if ((!remove.isEmpty() || !replace.isEmpty()) && changed[0] == 0) {
            diagnostics.add(Diagnostic.warning("UY095", target.value().span(),
                    "`loot.modify` 没有匹配到任何条目（`" + target.key() + "`）"));
        }
        tables.add(new LootTable(target.key(), dataPath(target.key()),
                JsonWriter.write(table), target.keySpan()));
    }

    private static boolean mutateEntry(Object node, Set<String> remove,
                                       Map<String, String> replace, int[] changed) {
        if (!(node instanceof Map<?, ?> rawEntry)) {
            return false;
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> entry = (Map<String, Object>) rawEntry;
        String type = String.valueOf(entry.get("type"));
        if (entry.get("name") instanceof String name
                && (type.equals("minecraft:item") || type.equals("minecraft:tag"))) {
            String key = type.equals("minecraft:tag") ? "#" + name : name;
            if (remove.contains(key) || remove.contains(name)) {
                changed[0]++;
                return true;
            }
            String replacement = replace.get(key);
            if (replacement == null) {
                replacement = replace.get(name);
            }
            if (replacement != null) {
                if (replacement.startsWith("#")) {
                    entry.put("type", "minecraft:tag");
                    entry.put("name", replacement.substring(1));
                } else {
                    entry.put("type", "minecraft:item");
                    entry.put("name", replacement);
                }
                changed[0]++;
            }
        }
        if (entry.get("children") instanceof List<?> children) {
            List<Object> mutable = new ArrayList<>(children);
            mutable.removeIf(child -> mutateEntry(child, remove, replace, changed));
            entry.put("children", mutable);
        }
        return false;
    }

    private static Set<String> parseRemove(YamlMap body, List<Diagnostic> diagnostics) {
        YamlEntry entry = body.entry("remove").orElse(null);
        if (entry == null) {
            return Set.of();
        }
        if (!(entry.value() instanceof YamlSeq seq)) {
            diagnostics.add(Diagnostic.error("UY071", entry.value().span(),
                    "`remove` 必须是列表"));
            return null;
        }
        Set<String> result = new java.util.LinkedHashSet<>();
        for (YamlNode item : seq.items()) {
            if (item instanceof YamlScalar scalar && scalar.value() instanceof String text) {
                result.add(text);
            } else {
                diagnostics.add(Diagnostic.error("UY071", item.span(),
                        "`remove` 的每一项都应是 id 或 #tag"));
                return null;
            }
        }
        return result;
    }

    private static Map<String, String> parseReplace(YamlMap body, List<Diagnostic> diagnostics) {
        YamlEntry entry = body.entry("replace").orElse(null);
        if (entry == null) {
            return Map.of();
        }
        if (!(entry.value() instanceof YamlMap map)) {
            diagnostics.add(Diagnostic.error("UY071", entry.value().span(),
                    "`replace` 必须是映射（旧 id -> 新 id）"));
            return null;
        }
        Map<String, String> result = new LinkedHashMap<>();
        for (YamlEntry pair : map.entries()) {
            if (pair.value() instanceof YamlScalar scalar
                    && scalar.value() instanceof String value) {
                result.put(pair.key(), value);
            } else {
                diagnostics.add(Diagnostic.error("UY071", pair.value().span(),
                        "`replace` 的值必须是 id 或 #tag"));
                return null;
            }
        }
        return result;
    }

    private static Object parseRolls(YamlNode node, List<Diagnostic> diagnostics) {
        if (node instanceof YamlScalar scalar && scalar.value() instanceof Number number) {
            return number;
        }
        if (node instanceof YamlMap map) {
            YamlEntry min = map.entry("min").orElse(null);
            YamlEntry max = map.entry("max").orElse(null);
            if (min != null && max != null
                    && min.value() instanceof YamlScalar minValue
                    && minValue.value() instanceof Number minNumber
                    && max.value() instanceof YamlScalar maxValue
                    && maxValue.value() instanceof Number maxNumber) {
                return object("type", "minecraft:uniform",
                        "min", minNumber, "max", maxNumber);
            }
        }
        diagnostics.add(Diagnostic.error("UY071", node.span(),
                "`rolls` 必须是数字或 {min, max}"));
        return null;
    }

    /** 键不带 `/` 时按方块掉落处理，带 `/` 时视为完整战利品表路径。 */
    public static String dataPath(String id) {
        int colon = id.indexOf(':');
        String namespace = id.substring(0, colon);
        String path = id.substring(colon + 1);
        String dir = McVersion.current().dir("loot_table");
        return path.contains("/")
                ? "data/" + namespace + "/" + dir + "/" + path + ".json"
                : "data/" + namespace + "/" + dir + "/blocks/" + path + ".json";
    }

    private static LootTable one(YamlEntry entry, List<Diagnostic> diagnostics) {
        String id = entry.key();
        SourceSpan span = entry.keySpan();

        if (!ID.matcher(id).matches()) {
            diagnostics.add(Diagnostic.error("UY070", span, "战利品表 id `" + id + "` 不合法")
                    .withHint("格式为 namespace:path，例如 uniyaml:ruby_ore 或 minecraft:chests/simple_dungeon；"
                            + "全小写，只允许 a-z 0-9 _ . - /"));
            return null;
        }

        if (!(entry.value() instanceof YamlMap body)) {
            diagnostics.add(Diagnostic.error("UY071", entry.value().span(),
                            "战利品表 `" + id + "` 的值必须是映射")
                    .withHint("用 drops: [...] 描述掉落，或用 table: {...} 直接给完整表"));
            return null;
        }

        boolean ok = true;
        for (YamlEntry field : body.entries()) {
            if (!TABLE_FIELDS.contains(field.key())) {
                ok = false;
                diagnostics.add(Diagnostic.error("UY002", field.keySpan(),
                                "战利品表 `" + id + "` 没有选项 `" + field.key() + "`")
                        .withHint("可用选项: drops, table, type, random_sequence"));
            }
        }
        if (!ok) {
            return null;
        }

        String path = dataPath(id);
        boolean hasDrops = body.entry("drops").isPresent();
        boolean hasTable = body.entry("table").isPresent();

        if (hasDrops && hasTable) {
            diagnostics.add(Diagnostic.error("UY071", body.span(),
                            "战利品表 `" + id + "` 不能同时写 `drops` 和 `table`")
                    .withHint("要简写掉落就用 drops；要完整控制就用 table，二选一"));
            return null;
        }
        if (!hasDrops && !hasTable) {
            diagnostics.add(Diagnostic.error("UY071", body.span(),
                            "战利品表 `" + id + "` 既没有 `drops` 也没有 `table`")
                    .withHint("例如：\n  drops:\n    - item: uniyaml:ruby"));
            return null;
        }

        if (hasTable) {
            for (YamlEntry field : body.entries()) {
                if (!field.key().equals("table")) {
                    diagnostics.add(Diagnostic.error("UY071", field.keySpan(),
                                    "`table` 是完整表，不能再和 `" + field.key() + "` 混用")
                            .withHint("把 type / random_sequence 直接写进 table 里"));
                    return null;
                }
            }
            RawJson.Result raw = RawJson.tree(body.entry("table").get().value(), diagnostics);
            if (!raw.ok()) {
                return null;
            }
            if (!(raw.value() instanceof Map<?, ?>)) {
                diagnostics.add(Diagnostic.error("UY071", body.span(),
                        "`table` 必须是映射（一张完整的战利品表）"));
                return null;
            }
            return new LootTable(id, path, JsonWriter.write(raw.value()), span);
        }

        String type = "minecraft:block";
        YamlEntry typeEntry = body.entry("type").orElse(null);
        if (typeEntry != null) {
            String text = stringOf(typeEntry.value());
            if (text == null) {
                diagnostics.add(Diagnostic.error("UY071", typeEntry.value().span(),
                        "`type` 必须是字符串，例如 minecraft:block"));
                return null;
            }
            if (!ID.matcher(text).matches()) {
                diagnostics.add(Diagnostic.error("UY071", typeEntry.value().span(),
                        "战利品表类型 `" + text + "` 不合法").withHint("例如 minecraft:block、minecraft:chest"));
                return null;
            }
            type = text;
        }

        String randomSequence = id;
        YamlEntry sequenceEntry = body.entry("random_sequence").orElse(null);
        if (sequenceEntry != null) {
            String text = stringOf(sequenceEntry.value());
            if (text == null || !ID.matcher(text).matches()) {
                diagnostics.add(Diagnostic.error("UY071", sequenceEntry.value().span(),
                        "`random_sequence` 必须是合法 id，例如 " + id));
                return null;
            }
            randomSequence = text;
        }

        YamlNode dropsNode = body.entry("drops").get().value();
        if (!(dropsNode instanceof YamlSeq seq)) {
            diagnostics.add(Diagnostic.error("UY071", dropsNode.span(),
                            "`drops` 必须是列表")
                    .withHint("例如：\n  drops:\n    - item: uniyaml:ruby"));
            return null;
        }
        if (seq.items().isEmpty()) {
            diagnostics.add(Diagnostic.error("UY071", dropsNode.span(),
                    "`drops` 不能是空列表").withHint("至少写一项掉落，或删掉整张表"));
            return null;
        }

        List<Object> pools = new ArrayList<>();
        boolean dropsOk = true;
        for (YamlNode item : seq.items()) {
            Map<String, Object> pool = pool(item, type, diagnostics);
            if (pool == null) {
                dropsOk = false;
            } else {
                pools.add(pool);
            }
        }
        if (!dropsOk) {
            return null;
        }

        Map<String, Object> table = new LinkedHashMap<>();
        table.put("type", type);
        table.put("pools", pools);
        if (McVersion.current().writesRandomSequence()) {
            table.put("random_sequence", randomSequence);
        }
        return new LootTable(id, path, JsonWriter.write(table), span);
    }

    // ---------------------------------------------------------------- 掉落项

    private static Map<String, Object> pool(YamlNode node, String tableType, List<Diagnostic> diagnostics) {
        if (!(node instanceof YamlMap drop)) {
            diagnostics.add(Diagnostic.error("UY072", node.span(),
                    "`drops` 的每一项必须是映射").withHint("例如：\n  - item: uniyaml:ruby"));
            return null;
        }

        boolean ok = true;
        for (YamlEntry field : drop.entries()) {
            if (!DROP_FIELDS.contains(field.key())) {
                ok = false;
                diagnostics.add(Diagnostic.error("UY002", field.keySpan(),
                                "掉落项没有字段 `" + field.key() + "`")
                        .withHint("可用字段: item, tag, count, chance, weight, fortune, smelt, expand, "
                                + "silk_touch_only, no_silk_touch, explosion_decay"));
            }
        }
        if (!ok) {
            return null;
        }

        YamlEntry itemEntry = drop.entry("item").orElse(null);
        YamlEntry tagEntry = drop.entry("tag").orElse(null);
        if ((itemEntry == null) == (tagEntry == null)) {
            diagnostics.add(Diagnostic.error("UY072", drop.span(),
                            "每个掉落项必须且只能写 `item` 或 `tag` 之一")
                    .withHint("例如：{item: uniyaml:ruby} 或 {tag: c:raw_materials}"));
            return null;
        }

        YamlEntry nameEntry = itemEntry != null ? itemEntry : tagEntry;
        String name = stringOf(nameEntry.value());
        if (name == null || !ID.matcher(name).matches()) {
            diagnostics.add(Diagnostic.error("UY072", nameEntry.value().span(),
                            "掉落 id `" + nameEntry.value() + "` 不合法")
                    .withHint("格式为 namespace:path，例如 uniyaml:ruby 或 #c:raw_materials 里的 c:raw_materials"));
            return null;
        }

        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("type", tagEntry != null ? "minecraft:tag" : "minecraft:item");
        entry.put("name", name);
        if (tagEntry != null) {
            Boolean expand = optBool(drop, "expand", false, diagnostics);
            if (expand == null) {
                return null;
            }
            entry.put("expand", expand);
        }

        Integer weight = optInt(drop, "weight", diagnostics);
        if (drop.entry("weight").isPresent() && weight == null) {
            return null;
        }
        if (weight != null) {
            if (weight < 1) {
                diagnostics.add(Diagnostic.error("UY074", drop.entry("weight").get().value().span(),
                        "`weight` 必须 ≥ 1（权重为 0 的条目永远不会被选中）"));
                return null;
            }
            entry.put("weight", weight);
        }

        List<Object> conditions = new ArrayList<>();
        Double chance = optDouble(drop, "chance", diagnostics);
        if (drop.entry("chance").isPresent() && chance == null) {
            return null;
        }
        if (chance != null) {
            if (chance < 0.0 || chance > 1.0) {
                diagnostics.add(Diagnostic.error("UY074", drop.entry("chance").get().value().span(),
                        "`chance` 必须在 0 到 1 之间，实际是 " + chance));
                return null;
            }
            conditions.add(object("condition", "minecraft:random_chance", "chance", chance));
        }

        Boolean silkOnly = optBool(drop, "silk_touch_only", false, diagnostics);
        Boolean noSilk = optBool(drop, "no_silk_touch", false, diagnostics);
        if (silkOnly == null || noSilk == null) {
            return null;
        }
        if (silkOnly && noSilk) {
            diagnostics.add(Diagnostic.error("UY074", drop.span(),
                    "`silk_touch_only` 和 `no_silk_touch` 不能同时为 true"));
            return null;
        }
        if (silkOnly) {
            conditions.add(silkTouchCondition());
        }
        if (noSilk) {
            conditions.add(object("condition", "minecraft:inverted", "term", silkTouchCondition()));
        }
        YamlEntry conditionEntry = drop.entry("conditions").orElse(null);
        if (conditionEntry != null && !extraConditions(conditionEntry.value(), conditions, diagnostics)) {
            return null;
        }
        if (!conditions.isEmpty()) {
            entry.put("conditions", conditions);
        }

        List<Object> functions = new ArrayList<>();
        YamlEntry countEntry = drop.entry("count").orElse(null);
        if (countEntry != null) {
            Object count = countOf(countEntry.value(), diagnostics);
            if (count == null) {
                return null;
            }
            functions.add(object("function", "minecraft:set_count", "count", count));
        }

        Boolean smelt = optBool(drop, "smelt", false, diagnostics);
        Boolean fortune = optBool(drop, "fortune", false, diagnostics);
        if (smelt == null || fortune == null) {
            return null;
        }
        if (smelt) {
            functions.add(object("function", "minecraft:furnace_smelt"));
        }
        if (fortune) {
            functions.add(object(
                    "function", "minecraft:apply_bonus",
                    "enchantment", "minecraft:fortune",
                    "formula", "minecraft:uniform_bonus_count",
                    "parameters", object("bonusMultiplier", 1)));
        }

        // 方块掉落默认受爆炸衰减（和原版矿石一致）；非方块表默认不加
        boolean explosionDecay = tableType.equals("minecraft:block");
        YamlEntry decayEntry = drop.entry("explosion_decay").orElse(null);
        if (decayEntry != null) {
            Boolean value = optBool(drop, "explosion_decay", explosionDecay, diagnostics);
            if (value == null) {
                return null;
            }
            explosionDecay = value;
        }
        if (explosionDecay) {
            functions.add(object("function", "minecraft:explosion_decay"));
        }
        if (!functions.isEmpty()) {
            entry.put("functions", functions);
        }

        Map<String, Object> pool = new LinkedHashMap<>();
        pool.put("rolls", 1.0d);
        pool.put("bonus_rolls", 0.0d);
        pool.put("entries", List.of(entry));
        return pool;
    }

    /** 1.21.1 的精准采集断言：match_tool + 物品子谓词 enchantments。 */
    private static Map<String, Object> silkTouchCondition() {
        Map<String, Object> enchantment = object(
                "enchantments", "minecraft:silk_touch",
                "levels", object("min", 1));
        Map<String, Object> predicates = object("minecraft:enchantments", List.of(enchantment));
        return object(
                "condition", "minecraft:match_tool",
                "predicate", object("predicates", predicates));
    }

    // ---------------------------------------------------------------- 数量

    private static Object countOf(YamlNode node, List<Diagnostic> diagnostics) {
        if (node instanceof YamlScalar scalar) {
            if (scalar.value() instanceof Number number) {
                int value = number.intValue();
                if (value < 0) {
                    diagnostics.add(Diagnostic.error("UY073", scalar.span(),
                            "`count` 不能是负数，实际是 " + value));
                    return null;
                }
                return value;
            }
            if (scalar.value() instanceof String text) {
                return rangeOf(text.trim(), scalar.span(), diagnostics);
            }
        }

        if (node instanceof YamlMap map) {
            if (map.entry("min").isPresent() && map.entry("max").isPresent()) {
                Integer min = optInt(map, "min", diagnostics);
                Integer max = optInt(map, "max", diagnostics);
                if (min == null || max == null) {
                    return null;
                }
                return uniform(min, max, node.span(), diagnostics);
            }
            if (map.entry("type").isPresent()) {
                // 完整数量提供器（例如 binomial）原样透传
                RawJson.Result raw = RawJson.tree(map, diagnostics);
                return raw.ok() ? raw.value() : null;
            }
            diagnostics.add(Diagnostic.error("UY073", map.span(),
                            "`count` 的映射要么写 {min, max}，要么写 {type: ...} 的完整提供器")
                    .withHint("例如：count: {min: 1, max: 3} 或 count: {type: minecraft:binomial, n: 1, p: 0.5}"));
            return null;
        }

        diagnostics.add(Diagnostic.error("UY073", node.span(),
                        "`count` 支持整数、\"1..3\" 区间，或 {min, max} 映射")
                .withHint("例如：count: 3 / count: \"1..3\" / count: {min: 1, max: 3}"));
        return null;
    }

    private static Object rangeOf(String text, SourceSpan span, List<Diagnostic> diagnostics) {
        Matcher matcher = RANGE.matcher(text);
        if (!matcher.matches()) {
            if (!text.isEmpty() && text.chars().allMatch(Character::isDigit)) {
                return Integer.parseInt(text);
            }
            diagnostics.add(Diagnostic.error("UY073", span,
                            "`count` 区间写法 `" + text + "` 不合法")
                    .withHint("用 \"最小..最大\"，例如 \"1..3\""));
            return null;
        }
        int min = Integer.parseInt(matcher.group(1));
        int max = Integer.parseInt(matcher.group(2));
        return uniform(min, max, span, diagnostics);
    }

    private static Object uniform(int min, int max, SourceSpan span, List<Diagnostic> diagnostics) {
        if (min > max) {
            diagnostics.add(Diagnostic.error("UY073", span,
                    "`count` 的最小值 " + min + " 大于最大值 " + max));
            return null;
        }
        return object("type", "minecraft:uniform", "min", min, "max", max);
    }

    // ---------------------------------------------------------------- 条件

    /** 掉落项上的条件：工具、附魔、击杀者、爆炸、概率。 */
    private static boolean extraConditions(YamlNode node, List<Object> out,
                                           List<Diagnostic> diagnostics) {
        if (!(node instanceof YamlSeq seq)) {
            diagnostics.add(Diagnostic.error("UY074", node.span(),
                            "`conditions` 必须是列表")
                    .withHint("例如：\n  conditions:\n    - tool: \"#minecraft:pickaxes\"\n"
                            + "    - chance: 0.1"));
            return false;
        }
        for (YamlNode item : seq.items()) {
            if (!(item instanceof YamlMap condition)) {
                diagnostics.add(Diagnostic.error("UY074", item.span(),
                        "`conditions` 的每一项必须是映射"));
                return false;
            }
            for (YamlEntry field : condition.entries()) {
                switch (field.key()) {
                    case "chance" -> {
                        Double chance = doubleOf(field.value());
                        if (chance == null || chance < 0 || chance > 1) {
                            diagnostics.add(Diagnostic.error("UY074", field.value().span(),
                                    "`chance` 必须在 0 到 1 之间"));
                            return false;
                        }
                        out.add(object("condition", "minecraft:random_chance", "chance", chance));
                    }
                    case "tool" -> {
                        String tool = stringOf(field.value());
                        if (tool == null || tool.isBlank()) {
                            diagnostics.add(Diagnostic.error("UY074", field.value().span(),
                                    "`tool` 必须是物品 id 或 \"#标签\""));
                            return false;
                        }
                        Map<String, Object> predicate = new LinkedHashMap<>();
                        predicate.put("items", List.of(tool));
                        out.add(object("condition", "minecraft:match_tool", "predicate", predicate));
                    }
                    case "enchantment" -> {
                        String enchantment = stringOf(field.value());
                        if (enchantment == null || !ID.matcher(enchantment).matches()) {
                            diagnostics.add(Diagnostic.error("UY074", field.value().span(),
                                    "`enchantment` 必须是附魔 id"));
                            return false;
                        }
                        int minLevel = 1;
                        YamlEntry levelEntry = condition.entry("min_level").orElse(null);
                        if (levelEntry != null) {
                            Integer level = intOf(levelEntry.value());
                            if (level == null || level < 1) {
                                diagnostics.add(Diagnostic.error("UY074", levelEntry.value().span(),
                                        "`min_level` 必须是 ≥1 的整数"));
                                return false;
                            }
                            minLevel = level;
                        }
                        Map<String, Object> levels = new LinkedHashMap<>();
                        levels.put("min", minLevel);
                        Map<String, Object> enchantmentPredicate = new LinkedHashMap<>();
                        enchantmentPredicate.put("enchantments", enchantment);
                        enchantmentPredicate.put("levels", levels);
                        Map<String, Object> predicates = new LinkedHashMap<>();
                        predicates.put("minecraft:enchantments", List.of(enchantmentPredicate));
                        Map<String, Object> toolPredicate = new LinkedHashMap<>();
                        toolPredicate.put("predicates", predicates);
                        out.add(object("condition", "minecraft:match_tool",
                                "predicate", toolPredicate));
                    }
                    case "killed_by_player" -> {
                        if (Boolean.TRUE.equals(boolOf(field.value()))) {
                            out.add(object("condition", "minecraft:killed_by_player"));
                        }
                    }
                    case "survives_explosion" -> {
                        if (Boolean.TRUE.equals(boolOf(field.value()))) {
                            out.add(object("condition", "minecraft:survives_explosion"));
                        }
                    }
                    case "min_level" -> {
                        // 由 enchantment 读取
                    }
                    default -> {
                        diagnostics.add(Diagnostic.error("UY002", field.keySpan(),
                                        "条件里没有字段 `" + field.key() + "`")
                                .withHint("可用: chance, tool, enchantment, min_level, "
                                        + "killed_by_player, survives_explosion"));
                        return false;
                    }
                }
            }
        }
        return true;
    }

    // ---------------------------------------------------------------- 取值工具

    private static String stringOf(YamlNode node) {
        return node instanceof YamlScalar scalar && scalar.value() instanceof String text ? text : null;
    }

    private static Double doubleOf(YamlNode node) {
        return node instanceof YamlScalar scalar && scalar.value() instanceof Number number
                ? number.doubleValue() : null;
    }

    private static Integer intOf(YamlNode node) {
        return node instanceof YamlScalar scalar && scalar.value() instanceof Number number
                ? number.intValue() : null;
    }

    private static Boolean boolOf(YamlNode node) {
        return node instanceof YamlScalar scalar && scalar.value() instanceof Boolean value
                ? value : null;
    }

    /** 可选布尔：字段不存在返回 fallback；存在但类型错返回 null（并报错）。 */
    private static Boolean optBool(YamlMap map, String key, boolean fallback, List<Diagnostic> diagnostics) {
        YamlEntry entry = map.entry(key).orElse(null);
        if (entry == null) {
            return fallback;
        }
        if (entry.value() instanceof YamlScalar scalar && scalar.value() instanceof Boolean value) {
            return value;
        }
        diagnostics.add(Diagnostic.error("UY074", entry.value().span(),
                "`" + key + "` 必须是布尔值（true / false）"));
        return null;
    }

    private static Integer optInt(YamlMap map, String key, List<Diagnostic> diagnostics) {
        YamlEntry entry = map.entry(key).orElse(null);
        if (entry == null) {
            return null;
        }
        if (entry.value() instanceof YamlScalar scalar && scalar.value() instanceof Number number) {
            return number.intValue();
        }
        diagnostics.add(Diagnostic.error("UY074", entry.value().span(),
                "`" + key + "` 必须是整数"));
        return null;
    }

    private static Double optDouble(YamlMap map, String key, List<Diagnostic> diagnostics) {
        YamlEntry entry = map.entry(key).orElse(null);
        if (entry == null) {
            return null;
        }
        if (entry.value() instanceof YamlScalar scalar && scalar.value() instanceof Number number) {
            return number.doubleValue();
        }
        diagnostics.add(Diagnostic.error("UY074", entry.value().span(),
                "`" + key + "` 必须是数字（0 到 1 之间）"));
        return null;
    }

    /** 保序构造 JSON 对象：Map.of 的迭代顺序不保证，会让产物哈希不稳定。 */
    static Map<String, Object> object(Object... pairs) {
        return com.uniyaml.core.JsonObjects.object(pairs);
    }
}
