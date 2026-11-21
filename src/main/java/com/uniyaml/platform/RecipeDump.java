package com.uniyaml.platform;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.uniyaml.core.JsonCanonical;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;

/**
 * 配方快照：把最终生效的配方导出成 {@code config/uniyaml/recipes.json}。
 *
 * <p>在 tick 里、配方移除之后写一次，保证快照反映的是"游戏实际看到的配方表"。</p>
 */
public final class RecipeDump {

    private static boolean written;

    private RecipeDump() {
    }

    public static void tick(MinecraftServer server) {
        if (written || server.getRecipeManager().getRecipes().isEmpty()) {
            return;
        }
        written = true;
        write(server);
    }

    public static void reset() {
        written = false;
    }

    public static void write(MinecraftServer server) {
        long started = System.nanoTime();
        var registries = server.registryAccess();
        List<Object> list = new ArrayList<>();
        Set<String> typesWithJson = new HashSet<>();
        int encoded = 0;

        for (RecipeHolder<?> holder : server.getRecipeManager().getRecipes()) {
            Recipe<?> recipe = holder.value();
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("id", holder.id().toString());
            entry.put("type", String.valueOf(BuiltInRegistries.RECIPE_TYPE.getKey(recipe.getType())));

            List<String> inputs = new ArrayList<>();
            boolean tagged = false;
            try {
                for (Ingredient ingredient : recipe.getIngredients()) {
                    for (ItemStack stack : ingredient.getItems()) {
                        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
                        if (!inputs.contains(id)) {
                            inputs.add(id);
                        }
                    }
                }
            } catch (Exception ignored) {
                // 动态配方可能没有静态输入
            }

            List<String> outputs = new ArrayList<>();
            try {
                ItemStack result = recipe.getResultItem(registries);
                if (!result.isEmpty()) {
                    outputs.add(BuiltInRegistries.ITEM.getKey(result.getItem()).toString());
                }
            } catch (Exception ignored) {
                // 同上
            }

            String namespace = holder.id().getNamespace();
            String typeKey = String.valueOf(BuiltInRegistries.RECIPE_TYPE.getKey(recipe.getType()));
            // 全量 1.5 万条 codec 编码会拖慢首次进入世界；只编码 uniyaml 配方和每类首个样本。
            if (namespace.equals("uniyaml") || typesWithJson.add(typeKey)) {
                try {
                    var ops = net.minecraft.resources.RegistryOps.create(
                            com.mojang.serialization.JsonOps.INSTANCE, registries);
                    @SuppressWarnings("unchecked")
                    var serializer = (net.minecraft.world.item.crafting.RecipeSerializer<Recipe<?>>)
                            (net.minecraft.world.item.crafting.RecipeSerializer<?>) recipe.getSerializer();
                    var encodedResult = serializer.codec().codec().encodeStart(ops, recipe);
                    var result = encodedResult.result();
                    if (result.isPresent()) {
                        entry.put("jsonText", result.get().toString());
                        encoded++;
                    }
                } catch (Exception ignored) {
                    // 个别配方无法编码就只保留输入/输出
                }
            }

            entry.put("inputs", inputs);
            entry.put("tagged", tagged);
            entry.put("outputs", outputs);
            list.add(entry);
        }

        Map<String, Object> root = new LinkedHashMap<>();
        root.put("recipes", list);

        Path file = Platforms.get().configDir().resolve("uniyaml/recipes.json");
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, JsonCanonical.write(root) + "\n", StandardCharsets.UTF_8);
            long elapsed = (System.nanoTime() - started) / 1_000_000L;
            com.uniyaml.UniYamlCommon.LOGGER.info(
                    "UniYAML: 已导出配方快照（{} 条，JSON 样本 {}，{} ms）→ {}",
                    list.size(), encoded, elapsed, file);
        } catch (Exception e) {
            com.uniyaml.UniYamlCommon.LOGGER.warn("UniYAML: 写出配方快照失败", e);
        }
    }
}
