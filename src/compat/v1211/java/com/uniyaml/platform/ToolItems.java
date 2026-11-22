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
            case "sword" -> new SwordItem(tier, properties);
            case "pickaxe" -> new PickaxeItem(tier, properties);
            case "axe" -> new AxeItem(tier, properties);
            case "shovel" -> new ShovelItem(tier, properties);
            case "hoe" -> new HoeItem(tier, properties);
            default -> null;
        };
    }
}
