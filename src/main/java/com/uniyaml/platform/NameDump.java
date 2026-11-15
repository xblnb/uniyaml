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

/**
 * 把"物品 id → 显示名"导出到 {@code config/uniyaml/names.<locale>.json}。
 *
 * <p>编辑器用它做两件事：补全时显示"玻璃"，以及允许直接输入"玻璃"搜到
 * {@code minecraft:glass}。服务端导出的是英文名（服务端没有客户端语言包），
 * 客户端按当前语言再导出一次，本地化名称优先。</p>
 */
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
                // 单个物品名解析失败不影响其它条目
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

    /** 流体名：交给平台实现（NeoForge 用 FluidType，其它加载器退回方块/桶名）。 */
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
                // 单个流体名解析失败不影响其它条目
            }
        }
        return names;
    }
}
