package com.uniyaml.core.loot;

import com.uniyaml.core.SourceSpan;

/**
 * 一张编译好的战利品表。
 *
 * <p>{@code path} 是数据包内的目标路径，{@code json} 是最终写进数据包的文本。
 * 保留 {@code span} 是为了在重复定义时把"第一次定义在哪"指出来。</p>
 */
public record LootTable(String id, String path, String json, SourceSpan span) {
}
