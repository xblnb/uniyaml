package com.uniyaml.core.loot;

import com.uniyaml.core.SourceSpan;

/** One generated loot table file. */
public record LootTable(String id, String path, String json, SourceSpan span) {
}
