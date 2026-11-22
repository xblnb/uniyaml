package com.uniyaml.platform;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Exports localized item names. */
public final class NameDump {

    private NameDump() {
    }

    public static void write(Path configDir, String locale) {
        Map<String, String> names = new TreeMap<>();
        for (ResourceLocation id : BuiltInRegistries.ITEM.keySet()) {
            try {
                String name = new ItemStack(BuiltInRegistries.ITEM.get(id)).getHoverName().getString();
                if (!name.isBlank()) {
                    names.put(id.toString(), name);
                }
            } catch (Exception ignored) {
            }
        }

        Map<String, Object> root = new LinkedHashMap<>();
        root.put("locale", locale);
        root.put("names", names);
        root.put("fluids", fluidNames());
        try {
            Path file = configDir.resolve("names." + locale + ".json");
            Files.createDirectories(configDir);
            Files.writeString(file, com.uniyaml.core.JsonCanonical.write(root) + "\n",
                    StandardCharsets.UTF_8);
            com.uniyaml.UniYamlCommon.LOGGER.info(
                    "UniYAML: 已导出 {} 条物品显示名（{}）→ {}", names.size(), locale, file);
        } catch (Exception e) {
            com.uniyaml.UniYamlCommon.LOGGER.warn("UniYAML: 写出物品显示名失败", e);
        }
    }

    private static Map<String, String> fluidNames() {
        Map<String, String> names = new TreeMap<>();
        for (ResourceLocation id : BuiltInRegistries.FLUID.keySet()) {
            try {
                var fluid = BuiltInRegistries.FLUID.get(id);
                String name = Platforms.get().fluidName(fluid);
                if (name != null && !name.isBlank()) {
                    names.put(id.toString(), name);
                }
            } catch (Exception ignored) {
            }
        }
        return names;
    }
}
