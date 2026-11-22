package com.uniyaml.core.recipe;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Built-in recipe schemas. */
public final class RecipeSchemas {

    private static final Map<String, RecipeType> TYPES = new LinkedHashMap<>();

    private static final List<String> CRAFTING_CATEGORIES = List.of("building", "redstone", "equipment", "misc");
    private static final List<String> COOKING_CATEGORIES = List.of("food", "blocks", "misc");

    static {
        register(RecipeType.vanilla("minecraft:crafting_shaped",
                RecipeField.required("pattern", RecipeKind.PATTERN, "1~3 行、每行 1~3 个字符，空格表示空位"),
                RecipeField.required("key", RecipeKind.KEY_MAP, "字符 -> 原料，例如 {R: uniyaml:ruby}"),
                RecipeField.required("result", RecipeKind.ITEM_STACK, "产物"),
                RecipeField.optional("group", RecipeKind.STRING, "配方书分组"),
                RecipeField.enumField("category", false, CRAFTING_CATEGORIES, "配方书分类，默认 misc"),
                RecipeField.optional("show_notification", RecipeKind.BOOL, "是否弹出解锁提示，默认 true")));

        register(RecipeType.vanilla("minecraft:crafting_shapeless",
                RecipeField.required("ingredients", RecipeKind.INGREDIENT_LIST, "原料列表（1~9 个）"),
                RecipeField.required("result", RecipeKind.ITEM_STACK, "产物"),
                RecipeField.optional("group", RecipeKind.STRING, "配方书分组"),
                RecipeField.enumField("category", false, CRAFTING_CATEGORIES, "配方书分类，默认 misc")));

        for (String cooking : List.of("minecraft:smelting", "minecraft:blasting",
                "minecraft:smoking", "minecraft:campfire_cooking")) {
            register(RecipeType.vanilla(cooking,
                    RecipeField.required("ingredient", RecipeKind.INGREDIENT, "原料"),
                    RecipeField.required("result", RecipeKind.ITEM_STACK, "产物"),
                    RecipeField.optional("experience", RecipeKind.FLOAT, "经验值，默认 0"),
                    RecipeField.optional("cookingtime", RecipeKind.INT, "烹饪时间（tick）"),
                    RecipeField.optional("group", RecipeKind.STRING, "配方书分组"),
                    RecipeField.enumField("category", false, COOKING_CATEGORIES, "配方书分类，默认 misc")));
        }

        register(RecipeType.vanilla("minecraft:stonecutting",
                RecipeField.required("ingredient", RecipeKind.INGREDIENT, "原料"),
                RecipeField.required("result", RecipeKind.ITEM_STACK, "产物"),
                RecipeField.optional("group", RecipeKind.STRING, "配方书分组")));

        register(RecipeType.vanilla("minecraft:smithing_transform",
                RecipeField.required("template", RecipeKind.INGREDIENT, "锻造模板"),
                RecipeField.required("base", RecipeKind.INGREDIENT, "底材"),
                RecipeField.required("addition", RecipeKind.INGREDIENT, "添加物（注意是单数）"),
                RecipeField.required("result", RecipeKind.ITEM_STACK, "产物")));

        register(RecipeType.vanilla("minecraft:smithing_trim",
                RecipeField.required("template", RecipeKind.INGREDIENT, "锻造模板"),
                RecipeField.required("base", RecipeKind.INGREDIENT, "底材"),
                RecipeField.required("addition", RecipeKind.INGREDIENT, "添加物")));

        for (String special : List.of(
                "minecraft:crafting_special_armordye",
                "minecraft:crafting_special_bookcloning",
                "minecraft:crafting_special_mapcloning",
                "minecraft:crafting_special_mapextending",
                "minecraft:crafting_special_firework_rocket",
                "minecraft:crafting_special_firework_star",
                "minecraft:crafting_special_firework_star_fade",
                "minecraft:crafting_special_repairitem",
                "minecraft:crafting_special_tippedarrow",
                "minecraft:crafting_special_bannerduplicate",
                "minecraft:crafting_special_banneraddpattern",
                "minecraft:crafting_special_shielddecoration",
                "minecraft:crafting_special_shulkerboxcoloring",
                "minecraft:crafting_special_suspiciousstew")) {
            register(RecipeType.vanilla(special));
        }
    }

    private RecipeSchemas() {
    }

    private static void register(RecipeType type) {
        TYPES.put(type.id(), type);
    }

    public static RecipeType get(String id) {
        RecipeType known = TYPES.get(id);
        return known != null ? known : RecipeType.unknown(id);
    }

    public static Collection<RecipeType> all() {
        return List.copyOf(TYPES.values());
    }

    public static int knownCount() {
        return TYPES.size();
    }
}
