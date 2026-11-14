package com.uniyaml.core.recipe;

import java.util.List;

/**
 * 配方在匹配时的只读视图：不带任何 Minecraft 类型，方便离线测试过滤语义。
 */
public interface RecipeView {

    /** 完整配方 id，例如 {@code minecraft:torch}。 */
    String id();

    /** 配方类型 id，例如 {@code minecraft:crafting_shaped}。 */
    String type();

    /** 产物物品 id 列表（通常一个）。 */
    List<String> outputs();

    /** 所有输入格子里出现过的物品 id 列表。 */
    List<String> inputs();
}
