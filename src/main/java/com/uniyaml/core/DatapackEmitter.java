package com.uniyaml.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.uniyaml.core.content.BlockDef;
import com.uniyaml.core.content.ContentCollector;
import com.uniyaml.core.content.ItemDef;

/**
 * 把所有脚本的指令汇总成"资源路径 -> JSON"。
 *
 * <p>为什么需要独立的一层：{@code items}/{@code blocks} 的标签必须跨文件聚合
 * （多个文件往同一个 tag 里加东西），所以不能像 {@code datapack} 那样一条指令独立产出。</p>
 */
public final class DatapackEmitter {

    /** 这些指令产出数据包内容，不交给运行时 handler 执行。 */
    public static final Set<String> DATA_DIRECTIVES =
            Set.of("recipes", "datapack", "items", "blocks", "recipe_remove", "tags", "recipes_patch",
                    "loot", "worldgen", "advancement");

    private DatapackEmitter() {
    }

    public static Map<String, String> emit(List<Instruction> instructions, List<Diagnostic> diagnostics) {
        Map<String, String> files = new LinkedHashMap<>();
        Map<String, ItemDef> items = new LinkedHashMap<>();
        Map<String, BlockDef> blocks = new LinkedHashMap<>();
        Map<String, com.uniyaml.core.loot.LootTable> lootTables = new LinkedHashMap<>();
        Map<String, com.uniyaml.core.worldgen.WorldgenFeature> worldgen = new LinkedHashMap<>();
        java.util.List<com.uniyaml.core.loot.LootCompiler.LootModifier> lootModifiers =
                new java.util.ArrayList<>();

        for (Instruction instruction : instructions) {
            switch (instruction.directive()) {
                case "recipes", "datapack" -> {
                    if (instruction.value() instanceof Map<?, ?> emitted) {
                        emitted.forEach((path, json) -> files.put(String.valueOf(path), String.valueOf(json)));
                    }
                }
                case "advancement" -> {
                    if (instruction.value() instanceof List<?> list) {
                        for (Object item : list) {
                            if (item instanceof com.uniyaml.core.advancement.AdvancementCompiler
                                    .Advancement advancement) {
                                files.put(advancement.path(), advancement.json());
                            }
                        }
                    }
                }
                case "loot" -> {
                    if (instruction.value() instanceof com.uniyaml.core.loot.LootCompiler.Compiled compiled) {
                        for (com.uniyaml.core.loot.LootTable table : compiled.tables()) {
                            var previous = lootTables.putIfAbsent(table.path(), table);
                            if (previous != null) {
                                diagnostics.add(duplicate("战利品表", table.id(), table.span(), previous.span()));
                            }
                        }
                        lootModifiers.addAll(compiled.modifiers());
                    } else if (instruction.value() instanceof List<?> tables) {
                        for (Object item : tables) {
                            if (item instanceof com.uniyaml.core.loot.LootTable table) {
                                var previous = lootTables.putIfAbsent(table.path(), table);
                                if (previous != null) {
                                    diagnostics.add(duplicate("战利品表", table.id(), table.span(), previous.span()));
                                }
                            }
                        }
                    }
                }
                case "worldgen" -> {
                    if (instruction.value() instanceof List<?> features) {
                        for (Object item : features) {
                            if (item instanceof com.uniyaml.core.worldgen.WorldgenFeature feature) {
                                var previous = worldgen.putIfAbsent(feature.id(), feature);
                                if (previous != null) {
                                    diagnostics.add(duplicate("世界生成", feature.id(), feature.span(), previous.span()));
                                }
                            }
                        }
                    }
                }
                case "items" -> {
                    if (instruction.value() instanceof Map<?, ?> emitted) {
                        for (Map.Entry<?, ?> entry : emitted.entrySet()) {
                            if (entry.getValue() instanceof ItemDef def) {
                                ItemDef previous = items.putIfAbsent(def.id(), def);
                                if (previous != null) {
                                    diagnostics.add(duplicate("物品", def.id(), def.span(), previous.span()));
                                }
                            }
                        }
                    }
                }
                case "blocks" -> {
                    if (instruction.value() instanceof Map<?, ?> emitted) {
                        for (Map.Entry<?, ?> entry : emitted.entrySet()) {
                            if (entry.getValue() instanceof BlockDef def) {
                                BlockDef previous = blocks.putIfAbsent(def.id(), def);
                                if (previous != null) {
                                    diagnostics.add(duplicate("方块", def.id(), def.span(), previous.span()));
                                }
                            }
                        }
                    }
                }
                default -> {
                    // 非数据指令，交给运行时 handler
                }
            }
        }

        files.putAll(ContentCollector.emit(items.values(), blocks.values()));

        // 战利品表：一张表一个文件，重复定义保留第一份并告警
        lootTables.values().forEach(table -> files.put(table.path(), table.json()));

        // 世界生成：一个特征产出 configured_feature / placed_feature / biome_modifier 三份
        worldgen.values().forEach(feature -> files.putAll(feature.files()));

        // 已有表的追加：GLM 文件 + neoforge 的全局清单
        if (!lootModifiers.isEmpty()) {
            java.util.List<String> entries = new java.util.ArrayList<>();
            for (com.uniyaml.core.loot.LootCompiler.LootModifier modifier : lootModifiers) {
                files.put(modifier.path(), modifier.json());
                entries.add(modifier.entryId());
            }
            java.util.Map<String, Object> global = new java.util.LinkedHashMap<>();
            global.put("replace", false);
            global.put("entries", entries);
            files.put("data/neoforge/loot_modifiers/global_loot_modifiers.json",
                    com.uniyaml.core.JsonWriter.write(global));
        }

        // 标签编辑（跨文件聚合）
        java.util.List<com.uniyaml.core.tags.TagCollector.TagDef> tagDefs = new java.util.ArrayList<>();
        for (Instruction instruction : instructions) {
            if ("tags".equals(instruction.directive())
                    && instruction.value() instanceof java.util.List<?> list) {
                for (Object item : list) {
                    if (item instanceof com.uniyaml.core.tags.TagCollector.TagDef def) {
                        tagDefs.add(def);
                    }
                }
            }
        }
        files.putAll(com.uniyaml.core.tags.TagCollector.emit(tagDefs, diagnostics));
        return files;
    }

    private static Diagnostic duplicate(String kind, String id, SourceSpan span, SourceSpan first) {
        return Diagnostic.warning("UY028", span, kind + " `" + id + "` 被重复定义，后一个被忽略")
                .withHint("第一次定义在 " + first.shortLocation());
    }
}
