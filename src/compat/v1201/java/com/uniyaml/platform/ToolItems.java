package com.uniyaml.platform;

import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.HoeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.PickaxeItem;
import net.minecraft.world.item.ShovelItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tier;

/**
 * 工具类物品的实例化：1.20.1 的构造器要显式给伤害/攻速加成
 * （1.21 把这些数折进了 {@code Tier} 与构造器签名）。
 *
 * <p>数值取 1.20.1 原版铁档同款常量；材质差异由 {@link Tier} 自身承担。</p>
 */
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
