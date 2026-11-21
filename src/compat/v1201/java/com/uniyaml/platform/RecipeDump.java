package com.uniyaml.platform;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.uniyaml.core.JsonCanonical;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;

/**
 * 配方快照：把最终生效的配方导出成 {@code config/uniyaml/recipes.json}。
 *
 * <p>1.20.1 版本：{@code RecipeManager} 直接返回 {@link Recipe}（没有
 * {@code RecipeHolder} 包装），而且 {@code RecipeSerializer} 只有
 * {@code fromJson}——JSON 序列化要到 1.20.2 才移到 codec。所以这里
 * <b>不写</b> {@code jsonText} 样本，只保留 id / type / inputs / outputs，
 * 编辑器的引用与拓扑分析照常工作，"查看实例"退化为不可用。</p>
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
            String expected = manifestHash() + "|" + server.getRecipeManager().getRecipes().size();
            return expected.equals(Files.readString(meta, StandardCharsets.UTF_8).trim());
        } catch (Exception ignored) {
            return false;
        }
    }

    public static void reset() {
        written = false;
    }

    private static String manifestHash() {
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

        for (Recipe<?> recipe : server.getRecipeManager().getRecipes()) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("id", recipe.getId().toString());
            entry.put("type", String.valueOf(BuiltInRegistries.RECIPE_TYPE.getKey(recipe.getType())));

            List<String> inputs = new ArrayList<>();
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

            entry.put("inputs", inputs);
            entry.put("tagged", false);
            entry.put("outputs", outputs);
            list.add(entry);
        }

        Map<String, Object> root = new LinkedHashMap<>();
        root.put("recipes", list);

        Path file = Platforms.get().configDir().resolve("uniyaml/recipes.json");
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, JsonCanonical.write(root) + "\n", StandardCharsets.UTF_8);
            Files.writeString(file.resolveSibling("recipes.meta"),
                    manifestHash() + "|" + list.size() + "\n", StandardCharsets.UTF_8);
            long elapsed = (System.nanoTime() - started) / 1_000_000L;
            com.uniyaml.UniYamlCommon.LOGGER.info(
                    "UniYAML: 已导出配方快照（{} 条，1.20.1 无 jsonText 样本，{} ms）→ {}",
                    list.size(), elapsed, file);
        } catch (Exception e) {
            com.uniyaml.UniYamlCommon.LOGGER.warn("UniYAML: 写出配方快照失败", e);
        }
    }
}
