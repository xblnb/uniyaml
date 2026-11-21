package com.uniyaml.core;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 目标 Minecraft 版本：决定数据包的**语法**，而不只是版本号。
 *
 * <p>1.20.1 与 1.21.1 之间的差异集中在四处，全部收口在这里：</p>
 *
 * <ol>
 *   <li><b>目录名</b>：1.21 起注册表目录改成单数（{@code recipe/}、{@code advancement/}、
 *       {@code loot_table/}、{@code tags/item/}），1.20.1 仍是复数
 *       （{@code recipes/}、{@code advancements/}、{@code loot_tables/}、{@code tags/items/}）；</li>
 *   <li><b>物品栈字段名</b>：1.20.5 起 {@code {"id": ...}}（1.21.1），之前是
 *       {@code {"item": ...}}（1.20.1）——配方产物、进度图标、模组配方简写都受影响；</li>
 *   <li><b>包格式号</b>：1.20.1 数据/资源都是 15 且没有 {@code supported_formats}
 *       （那是 1.20.2 才加的）；1.21.1 数据 48、资源 34；</li>
 *   <li><b>能力开关</b>：数据驱动附魔、战利品表 {@code random_sequence} 等只在较新版本写。</li>
 * </ol>
 *
 * <p>当前版本用 {@link #current()} 取，平台在启动时按真实游戏版本设置
 * （{@link #current(McVersion)}）；CLI/LSP 用 {@code --target} 指定，默认 1.21.1。</p>
 */
public enum McVersion {

    V1_20_1("1.20.1", 15, 15, false, false, false, false),
    V1_21_1("1.21.1", 48, 34, true, true, true, true);

    /** 1.21 的单数目录名 → 1.20.1 的复数目录名。 */
    private static final Map<String, String> PLURAL = Map.of(
            "recipe", "recipes",
            "advancement", "advancements",
            "loot_table", "loot_tables",
            "predicate", "predicates",
            "item_modifier", "item_modifiers",
            "function", "functions");

    /** 标签种类：1.21 单数 → 1.20.1 复数。 */
    private static final Map<String, String> TAG_PLURAL = Map.of(
            "item", "items",
            "block", "blocks",
            "fluid", "fluids",
            "entity_type", "entity_types",
            "game_event", "game_events",
            "damage_type", "damage_types",
            "banner_pattern", "banner_patterns",
            "instrument", "instruments",
            "painting_variant", "painting_variants");

    private final String id;
    private final int dataFormat;
    private final int resourceFormat;
    private final boolean singularDirectories;
    private final boolean stackIdKey;
    private final boolean supportedFormats;
    private final boolean randomSequence;

    McVersion(String id, int dataFormat, int resourceFormat, boolean singularDirectories,
              boolean stackIdKey, boolean supportedFormats, boolean randomSequence) {
        this.id = id;
        this.dataFormat = dataFormat;
        this.resourceFormat = resourceFormat;
        this.singularDirectories = singularDirectories;
        this.stackIdKey = stackIdKey;
        this.supportedFormats = supportedFormats;
        this.randomSequence = randomSequence;
    }

    private static volatile McVersion current = V1_21_1;

    public static McVersion current() {
        return current;
    }

    public static void current(McVersion version) {
        current = version == null ? V1_21_1 : version;
    }

    /** 解析 {@code --target}：接受 {@code 1.20.1} / {@code v1_20_1} / 枚举名。 */
    public static McVersion of(String text) {
        if (text == null) {
            return null;
        }
        String value = text.trim();
        for (McVersion version : values()) {
            if (version.id.equals(value) || version.name().equalsIgnoreCase(value)
                    || version.name().equalsIgnoreCase("V" + value.replace('.', '_'))) {
                return version;
            }
        }
        return null;
    }

    public static List<McVersion> all() {
        return List.of(values());
    }

    public String id() {
        return id;
    }

    public int dataPackFormat() {
        return dataFormat;
    }

    public int resourcePackFormat() {
        return resourceFormat;
    }

    /** {@code pack.mcmeta} 里是否写 {@code supported_formats}（1.20.2 起才有）。 */
    public boolean supportsSupportedFormats() {
        return supportedFormats;
    }

    /** 物品栈 JSON 的 id 字段名：{@code id}（1.21.1）或 {@code item}（1.20.1）。 */
    public String stackKey() {
        return stackIdKey ? "id" : "item";
    }

    /** 战利品表是否写 {@code random_sequence}。 */
    public boolean writesRandomSequence() {
        return randomSequence;
    }

    /**
     * 数据包目录名。入参用 1.21 的写法（{@code recipe} / {@code advancement} /
     * {@code loot_table} / {@code tags/item} ...），返回目标版本的真实目录。
     */
    public String dir(String canonical) {
        if (singularDirectories) {
            return canonical;
        }
        if (canonical.startsWith("tags/")) {
            return "tags/" + tagKind(canonical.substring("tags/".length()));
        }
        String plural = PLURAL.get(canonical);
        return plural == null ? canonical : plural;
    }

    /** 单个标签种类（{@code item} → {@code items}）。 */
    public String tagKind(String kind) {
        if (singularDirectories) {
            return kind;
        }
        return TAG_PLURAL.getOrDefault(kind, kind);
    }

    /** 完整数据包路径：{@code data/<ns>/<dir>/<path>.json}。 */
    public String dataPath(String namespace, String canonicalDir, String path) {
        return "data/" + namespace + "/" + dir(canonicalDir) + "/" + path + ".json";
    }

    /** 把任意版本的目录名归一到 1.21 写法，便于内部只认一套键。 */
    public static String canonicalDir(String dir) {
        for (Map.Entry<String, String> entry : PLURAL.entrySet()) {
            if (dir.equals(entry.getValue())) {
                return entry.getKey();
            }
        }
        if (dir.startsWith("tags/")) {
            String kind = dir.substring("tags/".length());
            for (Map.Entry<String, String> entry : TAG_PLURAL.entrySet()) {
                if (kind.equals(entry.getValue())) {
                    return "tags/" + entry.getKey();
                }
            }
        }
        return dir;
    }

    /** 反向表：1.20.1 目录 → 1.21 目录（供解析旧数据包路径用）。 */
    public static Map<String, String> canonicalDirectories() {
        Map<String, String> map = new LinkedHashMap<>();
        PLURAL.forEach((singular, plural) -> map.put(plural, singular));
        return Map.copyOf(map);
    }
}
