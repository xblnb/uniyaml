package com.uniyaml.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.uniyaml.core.registry.RegistrySnapshot;

/**
 * 原生数据包里"目录 + JSON 形状"的轻量校验。
 *
 * <p>这里只做本地能确定的事：路径是否落在合法目录、必填字段是否存在、标签里的
 * 物品/方块/流体 id 是否在注册表快照里。至于每个模组自定义注册表的内容，留给契约/游戏。</p>
 */
public final class DatapackSchema {

    /** 1.21.1 常见数据包目录；也用于补全和路径简写的识别。 */
    public static final List<String> DIRECTORIES = List.of(
            "advancement", "loot_table", "recipe", "predicate", "item_modifier", "function",
            "tags/item", "tags/block", "tags/entity_type", "tags/fluid", "tags/game_event",
            "tags/damage_type", "tags/banner_pattern", "tags/instrument", "tags/painting_variant",
            "tags/worldgen/biome", "tags/worldgen/structure", "tags/worldgen/flat_level_generator_preset",
            "structure", "structure_set", "template_pool", "processor_list",
            "worldgen/configured_feature", "worldgen/placed_feature", "worldgen/biome",
            "worldgen/noise", "worldgen/density_function", "worldgen/noise_settings",
            "worldgen/multi_noise_biome_source_parameter_list",
            "dimension", "dimension_type", "damage_type", "enchantment", "jukebox_song",
            "painting_variant", "banner_pattern", "trim_material", "trim_pattern", "instrument",
            "chat_type", "wolf_variant", "cat_variant", "frog_variant");

    private DatapackSchema() {
    }

    /** 目录部分，例如 {@code tags/item}、{@code loot_table}。 */
    public static String directoryOf(String path) {
        String rest = path;
        int slash = rest.indexOf('/');
        if (slash < 0) {
            return "";
        }
        rest = rest.substring(slash + 1); // 去掉 data
        slash = rest.indexOf('/');
        if (slash < 0) {
            return "";
        }
        rest = rest.substring(slash + 1); // 去掉命名空间
        if (rest.endsWith(".json")) {
            rest = rest.substring(0, rest.length() - 5);
        } else if (rest.endsWith(".mcfunction")) {
            rest = rest.substring(0, rest.length() - 11);
        }
        String best = "";
        for (String dir : DIRECTORIES) {
            if ((rest.equals(dir) || rest.startsWith(dir + "/")) && dir.length() > best.length()) {
                best = dir;
            }
        }
        if (!best.isEmpty()) {
            return best;
        }
        int cut = rest.indexOf('/');
        return cut < 0 ? rest : rest.substring(0, cut);
    }

    public static boolean knownDirectory(String dir) {
        return DIRECTORIES.contains(dir);
    }

    public static void validate(String path, Object value, SourceSpan span, List<Diagnostic> diagnostics) {
        String dir = directoryOf(path);
        if (dir.isEmpty()) {
            return;
        }
        if (dir.equals("advancement")) {
            validateAdvancement(value, span, diagnostics);
        } else if (dir.equals("loot_table")) {
            validateLootTable(value, span, diagnostics);
        } else if (dir.startsWith("tags/")) {
            validateTags(dir, value, span, diagnostics);
        } else if (dir.equals("item_modifier")) {
            requireString(value, "function", "item_modifier", span, diagnostics);
        } else if (dir.equals("recipe")) {
            requireString(value, "type", "recipe", span, diagnostics);
        } else if (dir.equals("predicate") && !(value instanceof Map<?, ?>)) {
            diagnostics.add(Diagnostic.error("UY090", span, "`predicate` 必须是对象"));
        } else if (dir.equals("structure_set")) {
            validateStructureSet(value, span, diagnostics);
        } else if (dir.equals("template_pool")) {
            validateTemplatePool(value, span, diagnostics);
        } else if (dir.equals("dimension")) {
            requireString(value, "type", "dimension", span, diagnostics);
        } else if (dir.equals("worldgen/biome")) {
            validateBiome(value, span, diagnostics);
        }
    }

    private static void validateAdvancement(Object value, SourceSpan span, List<Diagnostic> diagnostics) {
        if (!(value instanceof Map<?, ?> map)) {
            diagnostics.add(Diagnostic.error("UY090", span, "`advancement` 必须是对象"));
            return;
        }
        Object criteria = map.get("criteria");
        if (!(criteria instanceof Map<?, ?> criterionMap) || criterionMap.isEmpty()) {
            diagnostics.add(Diagnostic.error("UY090", span, "`advancement` 缺少非空的 `criteria`")
                    .withHint("criteria 里每一项形如：\n  has_ruby:\n    trigger: minecraft:inventory_changed"));
            return;
        }
        for (Map.Entry<?, ?> entry : criterionMap.entrySet()) {
            if (!(entry.getValue() instanceof Map<?, ?> criterion)
                    || !(criterion.get("trigger") instanceof String)) {
                diagnostics.add(Diagnostic.warning("UY090", span,
                        "criteria `" + entry.getKey() + "` 缺少字符串 `trigger`"));
            }
        }
    }

    private static void validateLootTable(Object value, SourceSpan span, List<Diagnostic> diagnostics) {
        if (!(value instanceof Map<?, ?> map)) {
            diagnostics.add(Diagnostic.error("UY090", span, "`loot_table` 必须是对象"));
            return;
        }
        Object pools = map.get("pools");
        if (!(pools instanceof List<?> poolList) || poolList.isEmpty()) {
            diagnostics.add(Diagnostic.error("UY090", span, "`loot_table` 缺少非空的 `pools`")
                    .withHint("pools 里每一项包含 rolls 与 entries；entries 的每一项要有 type"));
            return;
        }
        for (Object pool : poolList) {
            if (!(pool instanceof Map<?, ?> poolMap)) {
                diagnostics.add(Diagnostic.error("UY090", span, "`pools` 的每一项必须是对象"));
                continue;
            }
            Object entries = poolMap.get("entries");
            if (!(entries instanceof List<?> entryList) || entryList.isEmpty()) {
                diagnostics.add(Diagnostic.warning("UY090", span, "loot pool 没有 `entries`"));
                continue;
            }
            for (Object item : entryList) {
                if (!(item instanceof Map<?, ?> entryMap) || !(entryMap.get("type") instanceof String)) {
                    diagnostics.add(Diagnostic.warning("UY090", span,
                            "loot entry 缺少字符串 `type`"));
                }
            }
        }
    }

    private static void validateTags(String dir, Object value, SourceSpan span,
                                     List<Diagnostic> diagnostics) {
        if (!(value instanceof Map<?, ?> map)) {
            diagnostics.add(Diagnostic.error("UY090", span, "标签文件必须是对象"));
            return;
        }
        Object values = map.get("values");
        if (!(values instanceof List<?> list)) {
            diagnostics.add(Diagnostic.error("UY090", span, "标签文件缺少数组 `values`"));
            return;
        }
        if (!RegistrySnapshot.INSTANCE.loaded()) {
            return;
        }
        for (Object item : list) {
            String id = null;
            if (item instanceof String text) {
                id = text;
            } else if (item instanceof Map<?, ?> entry && entry.get("id") instanceof String text) {
                id = text;
            }
            if (id == null || id.startsWith("#")) {
                continue;
            }
            boolean known = switch (dir) {
                case "tags/item" -> RegistrySnapshot.INSTANCE.hasItem(id);
                case "tags/block" -> RegistrySnapshot.INSTANCE.hasBlock(id);
                case "tags/fluid" -> RegistrySnapshot.INSTANCE.hasFluid(id);
                default -> true;
            };
            if (!known) {
                diagnostics.add(Diagnostic.warning("UY092", span,
                                "标签里的 `" + id + "` 不在注册表快照里")
                        .withHint("确认模组已安装，并重启服务端刷新 registry.json"));
            }
        }
    }

    private static void validateStructureSet(Object value, SourceSpan span,
                                             List<Diagnostic> diagnostics) {
        if (!(value instanceof Map<?, ?> map)) {
            diagnostics.add(Diagnostic.error("UY090", span, "`structure_set` 必须是对象"));
            return;
        }
        Object structures = map.get("structures");
        if (!(structures instanceof List<?> list) || list.isEmpty()) {
            diagnostics.add(Diagnostic.error("UY090", span,
                    "`structure_set` 缺少非空的 `structures`"));
            return;
        }
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> entry) || !(entry.get("structure") instanceof String)) {
                diagnostics.add(Diagnostic.warning("UY090", span,
                        "structure_set 的每一项需要 `structure`"));
            }
        }
    }

    private static void validateTemplatePool(Object value, SourceSpan span,
                                             List<Diagnostic> diagnostics) {
        if (!(value instanceof Map<?, ?> map)) {
            diagnostics.add(Diagnostic.error("UY090", span, "`template_pool` 必须是对象"));
            return;
        }
        if (!map.containsKey("elements") && !map.containsKey("fallback")) {
            diagnostics.add(Diagnostic.error("UY090", span,
                    "`template_pool` 需要 `elements` 或 `fallback`"));
        }
    }

    private static void validateBiome(Object value, SourceSpan span,
                                      List<Diagnostic> diagnostics) {
        if (!(value instanceof Map<?, ?> map)) {
            diagnostics.add(Diagnostic.error("UY090", span, "`worldgen/biome` 必须是对象"));
            return;
        }
        if (!(map.get("effects") instanceof Map<?, ?>)) {
            diagnostics.add(Diagnostic.error("UY090", span,
                    "`worldgen/biome` 缺少 `effects` 对象"));
        }
    }

    private static void requireString(Object value, String key, String kind, SourceSpan span,
                                      List<Diagnostic> diagnostics) {
        if (!(value instanceof Map<?, ?> map)) {
            diagnostics.add(Diagnostic.error("UY090", span, "`" + kind + "` 必须是对象"));
            return;
        }
        if (!(map.get(key) instanceof String)) {
            diagnostics.add(Diagnostic.error("UY090", span,
                    "`" + kind + "` 缺少字符串 `" + key + "`"));
        }
    }

    /** 路径简写：{@code advancement/foo} → {@code data/<ns>/advancement/foo.json}。 */
    public static String fullPath(String key, String namespace) {
        String text = key.trim();
        String ns = namespace == null || namespace.isBlank() ? "uniyaml" : namespace;
        boolean function = text.endsWith(".mcfunction");
        if (text.startsWith("data/") || text.startsWith("assets/")) {
            String path = text.endsWith(".json") || text.endsWith(".mcfunction")
                    ? text
                    : text + (function ? "" : ".json");
            return adaptPath(path);
        }
        int colon = text.indexOf(':');
        if (colon > 0 && colon < text.indexOf('/')) {
            ns = text.substring(0, colon);
            text = text.substring(colon + 1);
        }
        // 简写也接受 1.20.1 的复数目录（loot_tables/... 与 loot_table/... 等价）
        String canonical = canonicalShorthand(text);
        String dir = directoryOf("data/x/" + canonical);
        if (!knownDirectory(dir)) {
            return "";
        }
        String rest = canonical;
        if (rest.endsWith(".json")) {
            rest = rest.substring(0, rest.length() - 5);
        } else if (rest.endsWith(".mcfunction")) {
            rest = rest.substring(0, rest.length() - 11);
        }
        boolean isFunction = dir.equals("function");
        return adaptPath("data/" + ns + "/" + rest + (isFunction ? ".mcfunction" : ".json"));
    }

    /** 把简写里的目录名归一到 1.21 写法：{@code loot_tables/x} → {@code loot_table/x}。 */
    private static String canonicalShorthand(String text) {
        int slash = text.indexOf('/');
        if (slash <= 0) {
            return text;
        }
        String head = text.substring(0, slash);
        String rest = text.substring(slash + 1);
        if (head.equals("tags")) {
            int second = rest.indexOf('/');
            if (second > 0) {
                String kind = rest.substring(0, second);
                return "tags/" + com.uniyaml.core.McVersion.canonicalDir("tags/" + kind).substring(5)
                        + rest.substring(second);
            }
            return text;
        }
        return com.uniyaml.core.McVersion.canonicalDir(head) + "/" + rest;
    }

    /**
     * 把 {@code data/<ns>/<dir>/...} 的目录段换成目标版本的写法。
     *
     * <p>用户可能照 1.20.1 的资料写 {@code loot_tables/}，也可能照 1.21 写
     * {@code loot_table/}；产物必须符合目标版本，所以统一在这里改写。</p>
     */
    public static String adaptPath(String path) {
        com.uniyaml.core.McVersion version = com.uniyaml.core.McVersion.current();
        if (path.startsWith("assets/")) {
            return path;
        }
        if (!path.startsWith("data/")) {
            return path;
        }
        int first = path.indexOf('/', "data/".length());
        if (first < 0) {
            return path;
        }
        int second = path.indexOf('/', first + 1);
        if (second < 0) {
            return path;
        }
        String namespace = path.substring("data/".length(), first);
        String dir = path.substring(first + 1, second);
        String rest = path.substring(second + 1);
        if (dir.equals("tags")) {
            int third = rest.indexOf('/');
            if (third <= 0) {
                return path;
            }
            String kind = rest.substring(0, third);
            return "data/" + namespace + "/tags/" + version.tagKind(kind) + "/"
                    + rest.substring(third + 1);
        }
        return "data/" + namespace + "/" + version.dir(com.uniyaml.core.McVersion.canonicalDir(dir))
                + "/" + rest;
    }
}
