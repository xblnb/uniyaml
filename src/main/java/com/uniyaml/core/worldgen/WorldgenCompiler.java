package com.uniyaml.core.worldgen;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import com.uniyaml.core.Diagnostic;
import com.uniyaml.core.JsonObjects;
import com.uniyaml.core.JsonWriter;
import com.uniyaml.core.RawJson;
import com.uniyaml.core.SourceSpan;
import com.uniyaml.core.Suggestions;
import com.uniyaml.core.YamlEntry;
import com.uniyaml.core.YamlMap;
import com.uniyaml.core.YamlNode;
import com.uniyaml.core.YamlScalar;
import com.uniyaml.core.YamlSeq;

/**
 * {@code worldgen:} 指令：用一份配置同时生成 configured_feature、placed_feature、biome_modifier。
 *
 * <pre>
 * worldgen:
 *   uniyaml:ruby_ore:
 *     ore:
 *       block: uniyaml:ruby_ore
 *       size: 9
 *       count: 4
 *       height: {min: -16, max: 48}
 *       targets: [stone_ore_replaceables, deepslate_ore_replaceables]
 *       biomes: "#minecraft:is_overworld"
 * </pre>
 *
 * <p><b>为什么这只是"启动期"指令</b>：世界生成注册表（configured_feature / placed_feature /
 * biome_modifier）在服务器对象构造<b>之前</b>由 {@code WorldLoader.load} 读取，{@code /reload}
 * 不会重读。所以内容必须在模组构造期就进虚拟数据包（见
 * {@link com.uniyaml.core.content.ContentBootstrap}），改完要重启；已生成的区块也不会重写。</p>
 *
 * <p><b>加载器差异</b>：{@code biome_modifier} 里的 {@code neoforge:add_features} 是 NeoForge
 * 的注册表；Fabric 不读它，因此 Fabric 上只生成特征、不会自动加进生物群系（启动时会有一条
 * 明确提示，而不是静默失效）。</p>
 */
public final class WorldgenCompiler {

    private static final Pattern ID = Pattern.compile("^[a-z0-9_.-]+:[a-z0-9_.-]+$");
    private static final Pattern TARGET_TAG = Pattern.compile("^[a-z0-9_.-]+:[a-z0-9_./-]+$");
    private static final Pattern BIOME_REF = Pattern.compile("^#?[a-z0-9_.-]+:[a-z0-9_./-]+$");

    private static final Set<String> BODY_FIELDS = Set.of("ore");
    private static final Set<String> ORE_FIELDS = Set.of("block", "size", "count", "targets", "height",
            "biomes", "step", "discard_chance_on_air_exposure");

    /** {@code GenerationStep.Decoration} 的枚举名。 */
    public static final List<String> STEPS = List.of(
            "raw_generation", "lakes", "local_modifications", "underground_structures", "surface_structures",
            "strongholds", "underground_ores", "underground_decoration", "fluid_springs",
            "vegetal_decoration", "top_layer_modification");

    private static final List<String> DEFAULT_TARGETS = List.of(
            "minecraft:stone_ore_replaceables", "minecraft:deepslate_ore_replaceables");

    private WorldgenCompiler() {
    }

    public static List<WorldgenFeature> compile(YamlMap node, List<Diagnostic> diagnostics) {
        List<WorldgenFeature> features = new ArrayList<>();
        for (YamlEntry entry : node.entries()) {
            WorldgenFeature feature = one(entry, diagnostics);
            if (feature != null) {
                features.add(feature);
            }
        }
        return List.copyOf(features);
    }

    private static WorldgenFeature one(YamlEntry entry, List<Diagnostic> diagnostics) {
        String id = entry.key();
        SourceSpan span = entry.keySpan();

        if (!ID.matcher(id).matches()) {
            diagnostics.add(Diagnostic.error("UY080", span, "世界生成特征 id `" + id + "` 不合法")
                    .withHint("格式为 namespace:path，不能带 `/`（它会用作文件名），"
                            + "例如 uniyaml:ruby_ore；全小写"));
            return null;
        }

        if (!(entry.value() instanceof YamlMap body)) {
            diagnostics.add(Diagnostic.error("UY081", entry.value().span(),
                            "世界生成 `" + id + "` 的值必须是映射")
                    .withHint("目前支持矿石：\n  ore:\n    block: uniyaml:ruby_ore"));
            return null;
        }

        boolean ok = true;
        for (YamlEntry field : body.entries()) {
            if (!BODY_FIELDS.contains(field.key())) {
                ok = false;
                diagnostics.add(Diagnostic.error("UY002", field.keySpan(),
                                "世界生成 `" + id + "` 没有选项 `" + field.key() + "`")
                        .withHint("可用选项: ore（目前只支持矿石特征）"));
            }
        }
        if (!ok) {
            return null;
        }

        YamlEntry oreEntry = body.entry("ore").orElse(null);
        if (oreEntry == null) {
            diagnostics.add(Diagnostic.error("UY081", body.span(),
                            "世界生成 `" + id + "` 缺少 `ore`")
                    .withHint("例如：\n  ore:\n    block: uniyaml:ruby_ore\n    size: 9\n    count: 4\n"
                            + "    height: {min: -16, max: 48}"));
            return null;
        }
        if (!(oreEntry.value() instanceof YamlMap ore)) {
            diagnostics.add(Diagnostic.error("UY081", oreEntry.value().span(),
                    "`ore` 必须是映射（block / size / count / height ...）"));
            return null;
        }

        boolean oreOk = true;
        for (YamlEntry field : ore.entries()) {
            if (!ORE_FIELDS.contains(field.key())) {
                oreOk = false;
                diagnostics.add(Diagnostic.error("UY002", field.keySpan(),
                                "`ore` 没有字段 `" + field.key() + "`")
                        .withHint("可用字段: block, size, count, targets, height, biomes, step, "
                                + "discard_chance_on_air_exposure"));
            }
        }
        if (!oreOk) {
            return null;
        }

        // block
        YamlEntry blockEntry = ore.entry("block").orElse(null);
        if (blockEntry == null) {
            diagnostics.add(Diagnostic.error("UY082", ore.span(), "`ore` 缺少必填字段 `block`")
                    .withHint("例如 block: uniyaml:ruby_ore"));
            return null;
        }
        String block = stringOf(blockEntry.value());
        if (block == null || !paddedId(block)) {
            diagnostics.add(Diagnostic.error("UY082", blockEntry.value().span(),
                            "`block` 必须是方块 id，实际是 `" + blockEntry.value() + "`")
                    .withHint("例如 uniyaml:ruby_ore"));
            return null;
        }

        // size / count
        Integer size = integerOf(ore, "size", 9, 1, 64, diagnostics);
        Integer count = integerOf(ore, "count", 2, 1, 64, diagnostics);
        if (size == null || count == null) {
            return null;
        }

        // targets
        List<Object> targets;
        YamlEntry targetsEntry = ore.entry("targets").orElse(null);
        if (targetsEntry == null) {
            targets = defaultTargets(block);
        } else {
            targets = targets(targetsEntry.value(), block, diagnostics);
            if (targets == null) {
                return null;
            }
        }

        // height
        YamlEntry heightEntry = ore.entry("height").orElse(null);
        if (heightEntry == null) {
            diagnostics.add(Diagnostic.error("UY083", ore.span(), "`ore` 缺少必填字段 `height`")
                    .withHint("例如 height: {min: -16, max: 48}（绝对 Y 坐标，均匀分布）"));
            return null;
        }
        Object height = height(heightEntry.value(), diagnostics);
        if (height == null) {
            return null;
        }

        // biomes
        YamlEntry biomesEntry = ore.entry("biomes").orElse(null);
        Object biomes = "#minecraft:is_overworld";
        boolean emitModifier = true;
        if (biomesEntry != null) {
            if (biomesEntry.value() instanceof YamlScalar scalar && scalar.value() instanceof Boolean value) {
                emitModifier = value;
            } else {
                Object parsed = biomes(biomesEntry.value(), diagnostics);
                if (parsed == null) {
                    return null;
                }
                biomes = parsed;
            }
        }

        // step
        String step = "underground_ores";
        YamlEntry stepEntry = ore.entry("step").orElse(null);
        if (stepEntry != null) {
            String text = stringOf(stepEntry.value());
            if (text == null || !STEPS.contains(text)) {
                StringBuilder hint = new StringBuilder("可选: ").append(String.join(", ", STEPS));
                if (text != null) {
                    Suggestions.closest(text, STEPS).ifPresent(suggestion ->
                            hint.insert(0, "你是不是想写 `" + suggestion + "`？\n"));
                }
                diagnostics.add(Diagnostic.error("UY084", stepEntry.value().span(),
                        "`step` 取值不合法：`" + stepEntry.value() + "`").withHint(hint.toString()));
                return null;
            }
            step = text;
        }

        // discard chance
        double discard = 0.0;
        YamlEntry discardEntry = ore.entry("discard_chance_on_air_exposure").orElse(null);
        if (discardEntry != null) {
            if (!(discardEntry.value() instanceof YamlScalar scalar)
                    || !(scalar.value() instanceof Number number)) {
                diagnostics.add(Diagnostic.error("UY082", discardEntry.value().span(),
                        "`discard_chance_on_air_exposure` 必须是 0 到 1 之间的数字"));
                return null;
            }
            discard = number.doubleValue();
            if (discard < 0.0 || discard > 1.0) {
                diagnostics.add(Diagnostic.error("UY082", discardEntry.value().span(),
                        "`discard_chance_on_air_exposure` 必须在 0 到 1 之间，实际是 " + discard));
                return null;
            }
        }

        int colon = id.indexOf(':');
        String namespace = id.substring(0, colon);
        String path = id.substring(colon + 1);
        String prefix = "data/" + namespace + "/worldgen/";

        Map<String, String> files = new LinkedHashMap<>();
        files.put(prefix + "configured_feature/" + path + ".json", JsonWriter.write(JsonObjects.object(
                "type", "minecraft:ore",
                "config", JsonObjects.object(
                        "size", size,
                        "discard_chance_on_air_exposure", discard,
                        "targets", targets))));

        List<Object> placement = List.of(
                JsonObjects.object("type", "minecraft:count", "count", count),
                JsonObjects.object("type", "minecraft:in_square"),
                JsonObjects.object("type", "minecraft:height_range", "height", height),
                JsonObjects.object("type", "minecraft:biome"));
        files.put(prefix + "placed_feature/" + path + ".json", JsonWriter.write(JsonObjects.object(
                "feature", id,
                "placement", placement)));

        if (emitModifier) {
            files.put(prefix + "biome_modifier/" + path + ".json", JsonWriter.write(JsonObjects.object(
                    "type", "neoforge:add_features",
                    "biomes", biomes,
                    "features", id,
                    "step", step)));
        }

        return new WorldgenFeature(id, files, span);
    }

    // ---------------------------------------------------------------- 子结构

    private static List<Object> defaultTargets(String block) {
        List<Object> targets = new ArrayList<>();
        for (String tag : DEFAULT_TARGETS) {
            targets.add(targetEntry(tag, block));
        }
        return List.copyOf(targets);
    }

    private static List<Object> targets(YamlNode node, String block, List<Diagnostic> diagnostics) {
        if (!(node instanceof YamlSeq seq)) {
            diagnostics.add(Diagnostic.error("UY082", node.span(),
                            "`targets` 必须是列表")
                    .withHint("例如：targets: [stone_ore_replaceables, deepslate_ore_replaceables]"));
            return null;
        }
        if (seq.items().isEmpty()) {
            diagnostics.add(Diagnostic.error("UY082", node.span(), "`targets` 不能为空"));
            return null;
        }

        List<Object> targets = new ArrayList<>();
        for (YamlNode item : seq.items()) {
            if (item instanceof YamlScalar scalar && scalar.value() instanceof String text) {
                String tag = text.contains(":") ? text : "minecraft:" + text;
                if (!TARGET_TAG.matcher(tag).matches()) {
                    diagnostics.add(Diagnostic.error("UY082", scalar.span(),
                            "替换目标标签 `" + text + "` 不合法").withHint("例如 minecraft:stone_ore_replaceables"));
                    return null;
                }
                targets.add(targetEntry(tag, block));
                continue;
            }

            if (item instanceof YamlMap map) {
                String tag = "minecraft:stone_ore_replaceables";
                YamlEntry tagEntry = map.entry("tag").orElse(null);
                if (tagEntry != null) {
                    String text = stringOf(tagEntry.value());
                    if (text == null || !TARGET_TAG.matcher(text.contains(":") ? text : "minecraft:" + text).matches()) {
                        diagnostics.add(Diagnostic.error("UY082", tagEntry.value().span(),
                                "`tag` 必须是方块标签 id，实际是 `" + tagEntry.value() + "`"));
                        return null;
                    }
                    tag = text.contains(":") ? text : "minecraft:" + text;
                }
                String state = block;
                YamlEntry blockEntry = map.entry("block").orElse(null);
                if (blockEntry != null) {
                    String text = stringOf(blockEntry.value());
                    if (text == null || !paddedId(text)) {
                        diagnostics.add(Diagnostic.error("UY082", blockEntry.value().span(),
                                "`block` 必须是方块 id，实际是 `" + blockEntry.value() + "`"));
                        return null;
                    }
                    state = text;
                }
                targets.add(targetEntry(tag, state));
                continue;
            }

            diagnostics.add(Diagnostic.error("UY082", item.span(),
                    "`targets` 的每一项必须是标签名或 {tag, block} 映射"));
            return null;
        }
        return List.copyOf(targets);
    }

    private static Map<String, Object> targetEntry(String tag, String block) {
        return JsonObjects.object(
                "state", JsonObjects.object("Name", block),
                "target", JsonObjects.object(
                        "predicate_type", "minecraft:tag_match",
                        "tag", tag));
    }

    /** {@code {min, max}} 生成绝对坐标均匀分布；带 {@code type} 的映射原样透传。 */
    private static Object height(YamlNode node, List<Diagnostic> diagnostics) {
        if (!(node instanceof YamlMap map)) {
            diagnostics.add(Diagnostic.error("UY083", node.span(),
                            "`height` 必须是映射")
                    .withHint("例如 height: {min: -16, max: 48}；或写完整的 {type: minecraft:trapezoid, ...}"));
            return null;
        }
        if (map.entry("type").isPresent()) {
            RawJson.Result raw = RawJson.tree(map, diagnostics);
            return raw.ok() ? raw.value() : null;
        }
        YamlEntry minEntry = map.entry("min").orElse(null);
        YamlEntry maxEntry = map.entry("max").orElse(null);
        if (minEntry == null || maxEntry == null) {
            diagnostics.add(Diagnostic.error("UY083", map.span(),
                            "`height` 需要同时写 `min` 和 `max`（绝对 Y 坐标）")
                    .withHint("例如 height: {min: -16, max: 48}"));
            return null;
        }
        Integer min = intValue(minEntry.value());
        Integer max = intValue(maxEntry.value());
        if (min == null || max == null) {
            diagnostics.add(Diagnostic.error("UY083", map.span(),
                    "`height` 的 `min` / `max` 必须是整数"));
            return null;
        }
        if (min > max) {
            diagnostics.add(Diagnostic.error("UY083", map.span(),
                    "`height` 的 min (" + min + ") 不能大于 max (" + max + ")"));
            return null;
        }
        return JsonObjects.object(
                "type", "minecraft:uniform",
                "min_inclusive", JsonObjects.object("absolute", min),
                "max_inclusive", JsonObjects.object("absolute", max));
    }

    /** 生物群系：单个 id / 标签，或列表。 */
    private static Object biomes(YamlNode node, List<Diagnostic> diagnostics) {
        if (node instanceof YamlScalar scalar && scalar.value() instanceof String text) {
            if (!BIOME_REF.matcher(text).matches()) {
                diagnostics.add(Diagnostic.error("UY084", scalar.span(),
                                "生物群系引用 `" + text + "` 不合法")
                        .withHint("例如 \"#minecraft:is_overworld\" 或 minecraft:plains"));
                return null;
            }
            return text;
        }
        if (node instanceof YamlSeq seq) {
            List<Object> values = new ArrayList<>();
            for (YamlNode item : seq.items()) {
                String text = stringOf(item);
                if (text == null || !BIOME_REF.matcher(text).matches()) {
                    diagnostics.add(Diagnostic.error("UY084", item.span(),
                            "生物群系引用不合法，实际是 `" + item + "`"));
                    return null;
                }
                values.add(text);
            }
            if (values.isEmpty()) {
                diagnostics.add(Diagnostic.error("UY084", node.span(), "`biomes` 不能是空列表"));
                return null;
            }
            return List.copyOf(values);
        }
        diagnostics.add(Diagnostic.error("UY084", node.span(),
                        "`biomes` 必须是字符串、字符串列表，或 false")
                .withHint("false 表示不生成 biome_modifier（自己用 datapack 接线）"));
        return null;
    }

    // ---------------------------------------------------------------- 工具

    private static Integer integerOf(YamlMap map, String key, int fallback, int min, int max,
                                     List<Diagnostic> diagnostics) {
        YamlEntry entry = map.entry(key).orElse(null);
        if (entry == null) {
            return fallback;
        }
        Integer value = intValue(entry.value());
        if (value == null) {
            diagnostics.add(Diagnostic.error("UY082", entry.value().span(),
                    "`" + key + "` 必须是整数"));
            return null;
        }
        if (value < min || value > max) {
            diagnostics.add(Diagnostic.error("UY082", entry.value().span(),
                    "`" + key + "` 必须在 " + min + " 到 " + max + " 之间，实际是 " + value));
            return null;
        }
        return value;
    }

    private static Integer intValue(YamlNode node) {
        if (node instanceof YamlScalar scalar && scalar.value() instanceof Number number) {
            double value = number.doubleValue();
            return value == Math.rint(value) ? number.intValue() : null;
        }
        return null;
    }

    private static String stringOf(YamlNode node) {
        return node instanceof YamlScalar scalar && scalar.value() instanceof String text ? text : null;
    }

    private static boolean paddedId(String id) {
        return id != null && Pattern.matches("^[a-z0-9_.-]+:[a-z0-9_./-]+$", id);
    }

    /** 保持 {@link LinkedHashSet} 的稳定顺序，给文档和补全用。 */
    public static Set<String> steps() {
        return new LinkedHashSet<>(STEPS);
    }
}
