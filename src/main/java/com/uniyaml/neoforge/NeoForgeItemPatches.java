package com.uniyaml.neoforge;

import java.util.List;

import com.uniyaml.UniYamlCommon;
import com.uniyaml.core.content.ItemPatch;
import com.uniyaml.platform.ItemPatchBootstrap;
import com.uniyaml.platform.Platforms;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Unit;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.neoforged.neoforge.event.ModifyDefaultComponentsEvent;

/**
 * Applies {@code items_patch:} through NeoForge's data-component event: no mixin, no bytecode, and
 * the patch survives a resource reload because components are attached once.
 */
public final class NeoForgeItemPatches {

    private NeoForgeItemPatches() {
    }

    public static void apply(ModifyDefaultComponentsEvent event) {
        List<ItemPatch> patches = ItemPatchBootstrap.load(
                Platforms.get().configDir().resolve("uniyaml/scripts"));
        if (patches.isEmpty()) {
            return;
        }
        int applied = 0;
        int missing = 0;
        for (ItemPatch patch : patches) {
            if (patch.tag()) {
                TagKey<Item> tag = TagKey.create(Registries.ITEM, ResourceLocation.parse(patch.id()));
                event.modifyMatching(item -> item.builtInRegistryHolder().is(tag),
                        builder -> apply(builder, patch));
                applied++;
                continue;
            }
            ResourceLocation id = ResourceLocation.tryParse(patch.id());
            if (id == null) {
                missing++;
                continue;
            }
            Item item = BuiltInRegistries.ITEM.get(id);
            if (item == Items.AIR && !"minecraft:air".equals(patch.id())) {
                missing++;
                UniYamlCommon.LOGGER.warn("UniYAML: items_patch 找不到物品 {}", patch.id());
                continue;
            }
            event.modify(item, builder -> apply(builder, patch));
            applied++;
        }
        UniYamlCommon.LOGGER.info("UniYAML: 应用 {} 条物品补丁（{} 条目标不存在）", applied, missing);
    }

    private static void apply(DataComponentPatch.Builder builder, ItemPatch patch) {
        if (patch.maxStackSize() != null) {
            builder.set(DataComponents.MAX_STACK_SIZE, patch.maxStackSize());
        }
        if (patch.maxDamage() != null) {
            builder.set(DataComponents.MAX_DAMAGE, patch.maxDamage());
        }
        if (patch.rarity() != null) {
            builder.set(DataComponents.RARITY, Rarity.valueOf(patch.rarity().toUpperCase(java.util.Locale.ROOT)));
        }
        if (patch.fireResistant() != null) {
            if (patch.fireResistant()) {
                builder.set(DataComponents.FIRE_RESISTANT, Unit.INSTANCE);
            } else {
                builder.remove(DataComponents.FIRE_RESISTANT);
            }
        }
        if (patch.glint() != null) {
            builder.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, patch.glint());
        }
        if (patch.food() != null) {
            builder.set(DataComponents.FOOD, food(patch.food()));
        }
    }

    private static FoodProperties food(ItemPatch.Food food) {
        FoodProperties.Builder builder = new FoodProperties.Builder()
                .nutrition(food.nutrition())
                .saturationModifier(food.saturation());
        if (food.alwaysEdible()) {
            builder.alwaysEdible();
        }
        if (food.fastToEat()) {
            builder.fast();
        }
        return builder.build();
    }
}
