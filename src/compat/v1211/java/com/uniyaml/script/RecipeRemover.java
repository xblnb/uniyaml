package com.uniyaml.script;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import com.mojang.logging.LogUtils;
import com.uniyaml.core.recipe.RecipeFilter;
import com.uniyaml.core.recipe.RecipeFilters;
import com.uniyaml.core.recipe.RecipeView;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import org.slf4j.Logger;

/**
 * Tick-driven removal: reapply only when the recipe count or the filter signature changes.
 *
 * <p>Not tied to the reload listener: our listener runs before vanilla {@code RecipeManager}
 * and reloads span ticks, so any fixed insertion point may act on the previous generation.
 * Counting recipes plus a filter signature makes it order-independent.</p>
 */
public final class RecipeRemover {

    private static final Logger LOGGER = LogUtils.getLogger();

    private static volatile String lastSignature = "";
    private static volatile int lastCount = -1;

    private RecipeRemover() {
    }

    /**
     * Tick-driven: reapply only when the recipe count or filter signature changed.
     */
    public static void onServerTick(MinecraftServer server) {
        List<RecipeFilter> filters = RecipeFilters.INSTANCE.get();
        if (filters.isEmpty()) {
            lastSignature = "";
            lastCount = -1;
            return;
        }

        int count = server.getRecipeManager().getRecipes().size();
        String signature = RecipeFilters.INSTANCE.signature();
        if (count == lastCount && signature.equals(lastSignature)) {
            return;
        }

        apply(server);
        lastSignature = signature;
        lastCount = server.getRecipeManager().getRecipes().size();
    }

    public static void apply(MinecraftServer server) {
        List<RecipeFilter> filters = RecipeFilters.INSTANCE.get();
        if (filters.isEmpty()) {
            return;
        }

        RecipeManager manager = server.getRecipeManager();
        Collection<RecipeHolder<?>> before = manager.getRecipes();
        HolderLookup.Provider registries = server.registryAccess();

        List<RecipeHolder<?>> kept = new ArrayList<>(before.size());
        int[] matched = new int[filters.size()];

        for (RecipeHolder<?> holder : before) {
            int index = firstMatch(filters, viewOf(holder, registries));
            if (index >= 0) {
                matched[index]++;
            } else {
                kept.add(holder);
            }
        }

        int removed = before.size() - kept.size();
        if (removed > 0) {
            manager.replaceRecipes(kept);
            LOGGER.info("UniYAML: 移除 {} 条配方（原 {} 条，剩余 {} 条）",
                    removed, before.size(), kept.size());
        } else {
            LOGGER.info("UniYAML: 配方过滤没有匹配到任何配方（{} 条条件）", filters.size());
        }

        for (int i = 0; i < filters.size(); i++) {
            if (matched[i] == 0 && removed > 0) {
                LOGGER.warn("UniYAML: 这条配方条件没有匹配到任何配方：{}", filters.get(i).describe());
            }
        }
    }

    private static int firstMatch(List<RecipeFilter> filters, RecipeView view) {
        for (int i = 0; i < filters.size(); i++) {
            if (filters.get(i).matches(view)) {
                return i;
            }
        }
        return -1;
    }

    private static RecipeView viewOf(RecipeHolder<?> holder, HolderLookup.Provider registries) {
        Recipe<?> recipe = holder.value();

        List<String> outputs = new ArrayList<>(1);
        try {
            ItemStack result = recipe.getResultItem(registries);
            if (!result.isEmpty()) {
                outputs.add(itemId(result));
            }
        } catch (Exception ignored) {
            // A few dynamic recipes have no static outputs; treat them as output-less.
        }

        List<String> inputs = new ArrayList<>();
        try {
            for (Ingredient ingredient : recipe.getIngredients()) {
                for (ItemStack stack : ingredient.getItems()) {
                    String id = itemId(stack);
                    if (!inputs.contains(id)) {
                        inputs.add(id);
                    }
                }
            }
        } catch (Exception ignored) {
            // Same: without inputs the recipe cannot match on input.
        }

        String type = String.valueOf(BuiltInRegistries.RECIPE_TYPE.getKey(recipe.getType()));
        String id = holder.id().toString();
        List<String> finalOutputs = List.copyOf(outputs);
        List<String> finalInputs = List.copyOf(inputs);

        return new RecipeView() {
            @Override
            public String id() {
                return id;
            }

            @Override
            public String type() {
                return type;
            }

            @Override
            public List<String> outputs() {
                return finalOutputs;
            }

            @Override
            public List<String> inputs() {
                return finalInputs;
            }
        };
    }

    private static String itemId(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }
}
