package com.uniyaml.platform;

import com.uniyaml.core.content.ItemDef;
import net.minecraft.world.item.Item;

/** Creates items with version-specific constructors. */
public final class ItemFactory {

    private ItemFactory() {
    }

    public static Item.Properties decorate(Item.Properties properties, ItemDef def) {
        if (Boolean.TRUE.equals(def.fireResistant())) {
            properties.fireResistant();
        }
        return properties;
    }

    public static java.util.List<String> unsupportedComponentFields(ItemDef def) {
        java.util.List<String> fields = new java.util.ArrayList<>();
        if (Boolean.TRUE.equals(def.unbreakable())) {
            fields.add("unbreakable");
        }
        if (Boolean.TRUE.equals(def.glint())) {
            fields.add("glint");
        }
        if (def.lore() != null && !def.lore().isEmpty()) {
            fields.add("lore");
        }
        if (def.attributes() != null && !def.attributes().isEmpty()) {
            fields.add("attributes");
        }
        return fields;
    }
    public static void food(Item.Properties properties, com.uniyaml.core.content.FoodDef food) {
        if (food == null) {
            return;
        }
        var builder = new net.minecraft.world.food.FoodProperties.Builder()
                .nutrition(food.nutrition())
                .saturationMod(food.saturation());
        if (food.alwaysEdible()) {
            builder.alwaysEat();
        }
        if (food.fast()) {
            builder.fast();
        }
        properties.food(builder.build());
    }
}