package com.uniyaml.core.worldgen;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import com.uniyaml.core.SourceSpan;

/**
 * 一个编译好的世界生成特征：一次产出三份数据包文件。
 *
 * <ul>
 *   <li>{@code worldgen/configured_feature/<路径>.json}</li>
 *   <li>{@code worldgen/placed_feature/<路径>.json}</li>
 *   <li>{@code worldgen/biome_modifier/<路径>.json}（可关闭）</li>
 * </ul>
 *
 * <p>{@code files} 用有序 Map 保存，保证多次编译产物逐字节一致。</p>
 */
public record WorldgenFeature(String id, Map<String, String> files, SourceSpan span) {

    public WorldgenFeature {
        files = Collections.unmodifiableMap(new LinkedHashMap<>(files));
    }
}
