package com.uniyaml.core;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Target Minecraft version and its datapack conventions. */
public enum McVersion {

    V1_20_1("1.20.1", 15, 15, false, false, false, false),
    V1_21_1("1.21.1", 48, 34, true, true, true, true);

    private static final Map<String, String> PLURAL = Map.of(
            "recipe", "recipes",
            "advancement", "advancements",
            "loot_table", "loot_tables",
            "predicate", "predicates",
            "item_modifier", "item_modifiers",
            "function", "functions");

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

    public boolean supportsSupportedFormats() {
        return supportedFormats;
    }

    public String stackKey() {
        return stackIdKey ? "id" : "item";
    }

    public boolean writesRandomSequence() {
        return randomSequence;
    }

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

    public String tagKind(String kind) {
        if (singularDirectories) {
            return kind;
        }
        return TAG_PLURAL.getOrDefault(kind, kind);
    }

    public String dataPath(String namespace, String canonicalDir, String path) {
        return "data/" + namespace + "/" + dir(canonicalDir) + "/" + path + ".json";
    }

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

    public static Map<String, String> canonicalDirectories() {
        Map<String, String> map = new LinkedHashMap<>();
        PLURAL.forEach((singular, plural) -> map.put(plural, singular));
        return Map.copyOf(map);
    }
}
