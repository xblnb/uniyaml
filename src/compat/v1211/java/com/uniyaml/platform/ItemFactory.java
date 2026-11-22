package com.uniyaml.platform;

import com.uniyaml.core.content.AttrMod;
import com.uniyaml.core.content.ItemDef;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.Unbreakable;

/** Creates items with version-specific constructors. */
public final class ItemFactory {

    private ItemFactory() {
    }

    public static Item.Properties decorate(Item.Properties properties, ItemDef def) {
        if (Boolean.TRUE.equals(def.fireResistant())) {
            properties.fireResistant();
        }
        if (Boolean.TRUE.equals(def.unbreakable())) {
            properties.component(DataComponents.UNBREAKABLE, new Unbreakable(true));
        }
        if (Boolean.TRUE.equals(def.glint())) {
            properties.component(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        }
        if (def.name() != null && !def.name().isBlank()) {
            properties.component(DataComponents.CUSTOM_NAME, Component.literal(def.name()));
        }
        if (def.lore() != null && !def.lore().isEmpty()) {
            properties.component(DataComponents.LORE,
                    new ItemLore(def.lore().stream().map(text -> (Component) Component.literal(text)).toList()));
        }
        if (def.attributes() != null && !def.attributes().isEmpty()) {
            ItemAttributeModifiers.Builder builder = ItemAttributeModifiers.builder();
            int index = 0;
            for (AttrMod mod : def.attributes()) {
                index++;
                var holder = BuiltInRegistries.ATTRIBUTE.getHolder(
                        com.uniyaml.compat.Ids.parse(mod.attribute()));
                if (holder.isEmpty()) {
                    continue;
                }
                builder.add(holder.get(), new AttributeModifier(
                                com.uniyaml.compat.Ids.of(def.namespace(),
                                        "attr_" + def.path() + "_" + index),
                                mod.amount(), operation(mod.operation())),
                        slot(mod.slot()));
            }
            properties.component(DataComponents.ATTRIBUTE_MODIFIERS, builder.build());
        }
        return properties;
    }

    private static AttributeModifier.Operation operation(String name) {
        return switch (name) {
            case "add_multiplied_base" -> AttributeModifier.Operation.ADD_MULTIPLIED_BASE;
            case "add_multiplied_total" -> AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL;
            default -> AttributeModifier.Operation.ADD_VALUE;
        };
    }

    private static EquipmentSlotGroup slot(String name) {
        return switch (name) {
            case "hand" -> EquipmentSlotGroup.HAND;
            case "mainhand" -> EquipmentSlotGroup.MAINHAND;
            case "offhand" -> EquipmentSlotGroup.OFFHAND;
            case "head" -> EquipmentSlotGroup.HEAD;
            case "chest" -> EquipmentSlotGroup.CHEST;
            case "legs" -> EquipmentSlotGroup.LEGS;
            case "feet" -> EquipmentSlotGroup.FEET;
            case "body" -> EquipmentSlotGroup.BODY;
            default -> EquipmentSlotGroup.ANY;
        };
    }
    public static void food(Item.Properties properties, com.uniyaml.core.content.FoodDef food) {
        if (food == null) {
            return;
        }
        var builder = new net.minecraft.world.food.FoodProperties.Builder()
                .nutrition(food.nutrition())
                .saturationModifier(food.saturation());
        if (food.alwaysEdible()) {
            builder.alwaysEdible();
        }
        if (food.fast()) {
            builder.fast();
        }
        properties.food(builder.build());
    }
}