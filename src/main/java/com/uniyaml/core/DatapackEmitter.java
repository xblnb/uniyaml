package com.uniyaml.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.uniyaml.core.content.BlockDef;
import com.uniyaml.core.content.ContentCollector;
import com.uniyaml.core.content.ItemDef;

/** Turns compiled instructions into datapack/asset files. */
public final class DatapackEmitter {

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
                }
            }
        }

        files.putAll(ContentCollector.emit(items.values(), blocks.values()));

        lootTables.values().forEach(table -> files.put(table.path(), table.json()));

        worldgen.values().forEach(feature -> files.putAll(feature.files()));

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
