package com.uniyaml.core.content;

import java.util.List;
import java.util.Map;

import com.uniyaml.core.SourceSpan;

/**
 * 一个方块定义。
 *
 * <p>会生成 blockstate、方块模型、物品模型三份资源；{@code tags} 是方块标签，
 * {@code itemTags} 是它的物品形态要加的物品标签。</p>
 */
public record BlockDef(String id, String model, String texture, String modelType,
                       Map<String, String> lang, List<String> tags, List<String> itemTags, SourceSpan span) {

    public String namespace() {
        return id.substring(0, id.indexOf(':'));
    }

    public String path() {
        return id.substring(id.indexOf(':') + 1);
    }
}
