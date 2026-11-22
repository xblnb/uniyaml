package com.uniyaml.core.content;

import java.util.List;
import java.util.Map;

import com.uniyaml.core.SourceSpan;

/** Declared item: model, texture, stack size, rarity, tool and tags. */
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

    public String textureRef() {
        return texture != null ? texture : namespace() + ":item/" + path();
    }

    public int effectiveStack() {
        if (stack != null) {
            return stack;
        }
        return durability != null || tool != null ? 1 : 64;
    }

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
