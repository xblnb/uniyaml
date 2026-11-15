package com.uniyaml.platform;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.uniyaml.core.Diagnostic;
import com.uniyaml.core.JsonCanonical;
import com.uniyaml.core.contract.ContractValidator;
import com.uniyaml.core.patch.RecipePatch;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.Resource;

/**
 * 运行时配方补丁：直接读资源管理器里的原始配方 JSON，按规则改写后写回我们的数据包。
 *
 * <p>不用"导出-再读"的快照，因为 resource manager 本来就是最准确的来源。</p>
 */
public final class RecipePatchRunner {

    private static final Set<String> INPUT_KEYS = Set.of("ingredients", "ingredient", "input",
            "inputs", "key", "template", "base", "addition");
    private static final Set<String> OUTPUT_KEYS = Set.of("result", "results", "output", "outputs");

    private enum Side {
        ROOT, INPUT, OUTPUT
    }

    private RecipePatchRunner() {
    }

    public static Map<String, String> apply(MinecraftServer server, List<RecipePatch> patches,
                                            List<Diagnostic> diagnostics) {
        Map<String, String> emitted = new LinkedHashMap<>();
        if (patches.isEmpty()) {
            return emitted;
        }

        Map<ResourceLocation, Resource> resources;
        try {
            resources = server.getResourceManager()
                    .listResources("recipe", location -> location.getPath().endsWith(".json"));
        } catch (Exception e) {
            diagnostics.add(Diagnostic.warning("UY057",
                    com.uniyaml.core.SourceSpan.point(
                            Platforms.get().configDir().resolve("uniyaml"), 1, 1),
                    "扫描配方资源失败，`recipes_patch` 跳过：" + e.getMessage()));
            return emitted;
        }

        Set<RecipePatch> matched = new LinkedHashSet<>();
        int patched = 0;

        for (var entry : resources.entrySet()) {
            ResourceLocation location = entry.getKey();
            // listResources("recipe") 返回的 path 带 "recipe/" 前缀
            String path = location.getPath();
            String bare = path.startsWith("recipe/") ? path.substring("recipe/".length()) : path;
            String id = location.getNamespace() + ":"
                    + bare.substring(0, bare.length() - ".json".length());

            Object parsed;
            try (var stream = entry.getValue().open()) {
                parsed = ContractValidator.read(
                        new String(stream.readAllBytes(), StandardCharsets.UTF_8));
            } catch (Exception ignored) {
                continue;
            }
            if (!(parsed instanceof Map<?, ?> rawMap)) {
                continue;
            }
            @SuppressWarnings("unchecked")
            Map<String, Object> json = new LinkedHashMap<>((Map<String, Object>) rawMap);

            List<String> inputs = new ArrayList<>();
            List<String> outputs = new ArrayList<>();
            collect(json, Side.ROOT, inputs, outputs);

            String type = json.get("type") instanceof String text ? text : "";
            var view = new com.uniyaml.core.recipe.RecipeView() {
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
                    return outputs;
                }

                @Override
                public List<String> inputs() {
                    return inputs;
                }
            };

            boolean changed = false;
            for (RecipePatch patch : patches) {
                if (!patch.match().matches(view)) {
                    continue;
                }
                Map<String, Object> before = json;
                json = patch.apply(json);
                if (!json.equals(before)) {
                    changed = true;
                    matched.add(patch);
                }
            }
            if (!changed) {
                continue;
            }

            emitted.put("data/" + location.getNamespace() + "/" + path,
                    JsonCanonical.write(json) + "\n");
            patched++;
        }

        for (RecipePatch patch : patches) {
            if (!matched.contains(patch)) {
                diagnostics.add(Diagnostic.warning("UY056", patch.span(),
                        "这条 `recipes_patch` 没有匹配到任何配方（或没有发生替换）"));
            }
        }
        if (patched > 0) {
            com.uniyaml.UniYamlCommon.LOGGER.info("UniYAML: `recipes_patch` 改写了 {} 条配方", patched);
        }
        return emitted;
    }

    private static void collect(Object value, Side side, List<String> inputs, List<String> outputs) {
        if (value instanceof Map<?, ?> map) {
            for (var entry : map.entrySet()) {
                String key = String.valueOf(entry.getKey());
                Side childSide = INPUT_KEYS.contains(key) ? Side.INPUT
                        : OUTPUT_KEYS.contains(key) ? Side.OUTPUT
                        : side;
                Object child = entry.getValue();
                if (child instanceof String text && text.contains(":")) {
                    String normalized = text.startsWith("#") ? text.substring(1) : text;
                    if (childSide == Side.INPUT) {
                        inputs.add(normalized);
                    } else if (childSide == Side.OUTPUT) {
                        outputs.add(normalized);
                    }
                } else {
                    collect(child, childSide, inputs, outputs);
                }
            }
            return;
        }
        if (value instanceof List<?> list) {
            for (Object item : list) {
                collect(item, side, inputs, outputs);
            }
        }
    }
}
