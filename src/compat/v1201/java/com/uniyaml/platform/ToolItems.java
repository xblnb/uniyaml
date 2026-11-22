package com.uniyaml.platform;

import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.HoeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.PickaxeItem;
import net.minecraft.world.item.ShovelItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tier;

/** Tool item constructors for both target versions. */
public final class ToolItems {

    private ToolItems() {
    }

    public static Item create(String kind, Tier tier, Item.Properties properties) {
        return switch (kind) {
            case "sword" -> new SwordItem(tier, 3, -2.4F, properties);
            case "pickaxe" -> new PickaxeItem(tier, 1, -2.8F, properties);
            case "axe" -> new AxeItem(tier, 6.0F, -3.2F, properties);
            case "shovel" -> new ShovelItem(tier, 1.5F, -3.0F, properties);
            case "hoe" -> new HoeItem(tier, -2, -1.0F, properties);
            default -> null;
        };
    }
}
