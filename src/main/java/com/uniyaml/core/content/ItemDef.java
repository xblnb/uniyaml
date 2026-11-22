package com.uniyaml.core.content;

import java.util.List;
import java.util.Map;

import com.uniyaml.core.SourceSpan;

/**
 * 一个物品定义。
 *
 * <p>{@code model}/{@code texture} 决定模型与贴图；{@code stack}/{@code rarity}/{@code durability}/
 * {@code food}/{@code tool}+{@code tier} 是注册物品时的真实属性（需要重启才生效）。</p>
 */
public record ItemDef(String id, String model, String texture, Integer stack, String rarity,
                      Integer durability, FoodDef food, String tool, String tier,
                      Boolean fireResistant, Boolean unbreakable, Boolean glint,
                      List<AttrMod> attributes, String name, List<String> lore,
                      Map<String, String> lang, List<String> tags, SourceSpan span) {

    public String namespace() {
        return id.substring(0, id.indexOf(':'));
    }

    public String path() {
        return id.substring(id.indexOf(':') + 1);
    }

    /** 模型里引用的贴图 id：用户指定优先，否则用 {@code ns:item/<path>}（贴图由资源包提供）。 */
    public String textureRef() {
        return texture != null ? texture : namespace() + ":item/" + path();
    }

    /** 有耐久或工具属性的物品，默认不可堆叠。 */
    public int effectiveStack() {
        if (stack != null) {
            return stack;
        }
        return durability != null || tool != null ? 1 : 64;
    }

    /** 人类可读的属性摘要，用于日志与 CLI 输出。 */
    public String summary() {
        StringBuilder text = new StringBuilder();
        if (tool != null) {
            text.append(tool).append('/').append(tier);
        }
        if (durability != null) {
            append(text, com.uniyaml.core.Docs.fmt("耐久 ", "durability ") + durability);
        }
        if (attributes != null && !attributes.isEmpty()) {
            append(text, com.uniyaml.core.Docs.fmt("属性 ", "attributes ") + attributes.size());
        }
        if (Boolean.TRUE.equals(fireResistant)) {
            append(text, com.uniyaml.core.Docs.fmt("抗火", "fire resistant"));
        }
        if (Boolean.TRUE.equals(unbreakable)) {
            append(text, com.uniyaml.core.Docs.fmt("不可破坏", "unbreakable"));
        }
        if (food != null) {
            append(text, com.uniyaml.core.Docs.fmt("食物 ", "food ") + food.nutrition() + "/" + food.saturation());
        }
        if (rarity != null) {
            append(text, com.uniyaml.core.Docs.fmt("稀有度 ", "rarity ") + rarity);
        }
        if (text.isEmpty()) {
            return com.uniyaml.core.Docs.fmt("普通", "common");
        }
        return text.toString();
    }

    private static void append(StringBuilder text, String part) {
        if (!text.isEmpty()) {
            text.append("，");
        }
        text.append(part);
    }
}
