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

/** Exports the original recipe map once, for removal-impact analysis. */
public final class RecipeDump {

    private static boolean written;

    private RecipeDump() {
    }

    public static void tick(MinecraftServer server) {
        if (written || server.getRecipeManager().getRecipes().isEmpty()) {
            return;
        }
        written = true;
        if (unchanged(server)) {
            com.uniyaml.UniYamlCommon.LOGGER.info("UniYAML: 配方快照未变化，跳过导出");
            return;
        }
        write(server);
    }

    private static boolean unchanged(MinecraftServer server) {
        try {
            Path config = Platforms.get().configDir().resolve("uniyaml");
            Path file = config.resolve("recipes.json");
            Path meta = config.resolve("recipes.meta");
            if (!Files.isRegularFile(file) || !Files.isRegularFile(meta)) {
                return false;
            }
            String manifest = Files.readString(config.resolve("manifest.json"), StandardCharsets.UTF_8);
            var matcher = java.util.regex.Pattern.compile("\"hash\"\\s*:\\s*\"([0-9a-f]+)\"").matcher(manifest);
            if (!matcher.find()) {
                return false;
            }
            String expected = matcher.group(1) + "|" + server.getRecipeManager().getRecipes().size();
            return expected.equals(Files.readString(meta, StandardCharsets.UTF_8).trim());
        } catch (Exception ignored) {
            return false;
        }
    }

    public static void reset() {
        written = false;
    }

    private static String manifestHash(MinecraftServer server) {
        try {
            String manifest = Files.readString(Platforms.get().configDir()
                    .resolve("uniyaml/manifest.json"), StandardCharsets.UTF_8);
            var matcher = java.util.regex.Pattern.compile("\"hash\"\\s*:\\s*\"([0-9a-f]+)\"").matcher(manifest);
            return matcher.find() ? matcher.group(1) : "";
        } catch (Exception ignored) {
            return "";
        }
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
                // Dynamic recipes may have no static inputs.
            }

            List<String> outputs = new ArrayList<>();
            try {
                ItemStack result = recipe.getResultItem(registries);
                if (!result.isEmpty()) {
                    outputs.add(BuiltInRegistries.ITEM.getKey(result.getItem()).toString());
                }
            } catch (Exception ignored) {
                // Same as above.
            }

            String namespace = holder.id().getNamespace();
            String typeKey = String.valueOf(BuiltInRegistries.RECIPE_TYPE.getKey(recipe.getType()));
            // Encoding all 15k recipes slows the first world join; encode uniyaml recipes plus one sample per type.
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
                    // If a recipe cannot be encoded, keep inputs/outputs only.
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
            Files.writeString(file.resolveSibling("recipes.meta"), manifestHash(server) + "|" + list.size() + "\n", StandardCharsets.UTF_8);
            long elapsed = (System.nanoTime() - started) / 1_000_000L;
            com.uniyaml.UniYamlCommon.LOGGER.info(
                    "UniYAML: 已导出配方快照（{} 条，JSON 样本 {}，{} ms）→ {}",
                    list.size(), encoded, elapsed, file);
        } catch (Exception e) {
            com.uniyaml.UniYamlCommon.LOGGER.warn("UniYAML: 写出配方快照失败", e);
        }
    }
}
