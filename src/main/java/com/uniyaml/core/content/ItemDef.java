package com.uniyaml.core.content;

import java.util.List;
import java.util.Map;

import com.uniyaml.core.SourceSpan;

/**
 * 一个物品定义。
 *
 * <p>{@code model}/{@code texture} 决定生成哪个模型 JSON；{@code stack}/{@code rarity}
 * 不影响数据包，是将来注册物品时用的属性，现在先存着。</p>
 */
public record ItemDef(String id, String model, String texture, Integer stack, String rarity,
                      Map<String, String> lang, List<String> tags, SourceSpan span) {

    public String namespace() {
        return id.substring(0, id.indexOf(':'));
    }

    public String path() {
        return id.substring(id.indexOf(':') + 1);
    }
}
