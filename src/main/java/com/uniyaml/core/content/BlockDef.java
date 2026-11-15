package com.uniyaml.core.content;

import java.util.List;
import java.util.Map;

import com.uniyaml.core.SourceSpan;

/**
 * 一个方块定义。
 *
 * <p>会生成 blockstate、方块模型、物品模型三份资源；{@code hardness}/{@code resistance}/
 * {@code light}/{@code sound}/{@code requiresTool} 是注册时的方块属性（需要重启才生效）。</p>
 */
public record BlockDef(String id, String model, String texture, String modelType, String blockType,
                       Float hardness, Float resistance, Integer light, String sound, Boolean requiresTool,
                       Map<String, String> lang, List<String> tags, List<String> itemTags, SourceSpan span) {

    public String namespace() {
        return id.substring(0, id.indexOf(':'));
    }

    public String path() {
        return id.substring(id.indexOf(':') + 1);
    }

    /** 模型里引用的贴图 id：用户指定优先，否则用 {@code ns:block/<path>}。 */
    public String textureRef() {
        return texture != null ? texture : namespace() + ":block/" + path();
    }

    public float effectiveHardness() {
        return hardness == null ? 2.0f : hardness;
    }

    public float effectiveResistance() {
        return resistance == null ? effectiveHardness() : resistance;
    }

    public String summary() {
        StringBuilder text = new StringBuilder();
        text.append("硬度 ").append(effectiveHardness());
        if (resistance != null) {
            text.append("，抗爆 ").append(resistance);
        }
        if (light != null && light > 0) {
            text.append("，发光 ").append(light);
        }
        if (sound != null) {
            text.append("，音效 ").append(sound);
        }
        if (Boolean.TRUE.equals(requiresTool)) {
            text.append("，需正确工具");
        }
        return text.toString();
    }
}
