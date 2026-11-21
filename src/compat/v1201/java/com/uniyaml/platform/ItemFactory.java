package com.uniyaml.platform;

import com.uniyaml.core.content.ItemDef;
import net.minecraft.world.item.Item;

/**
 * 1.20.1 版本的物品装饰。
 *
 * <p>1.20.1 没有数据组件（那是 1.20.5 才引入的），所以这里只能设置
 * {@code Item.Properties} 上真实存在的项：抗火。名称 / lore / 属性修饰 /
 * 附魔光效 / 不可破坏在这个版本需要自定义 Item 类或 NBT，
 * 已经由编译期诊断在目标为 1.20.1 时明确提示，而不是静默丢弃。</p>
 */
public final class ItemFactory {

    private ItemFactory() {
    }

    public static Item.Properties decorate(Item.Properties properties, ItemDef def) {
        if (Boolean.TRUE.equals(def.fireResistant())) {
            properties.fireResistant();
        }
        return properties;
    }

    /** 1.20.1 哪些字段拿不到（供编译期诊断使用，见 ContentCollector）。 */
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
    /** 食物属性：1.20.1 的 Builder 方法是 saturationMod / alwaysEat。 */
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