package com.uniyaml.platform;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;

import com.uniyaml.core.registry.RegistrySnapshot;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;

/**
 * 把当前注册表导出成快照，供离线引用校验使用。
 *
 * <p>输出 {@code config/uniyaml/registry.json}。数据量在几千条量级，启动时执行一次，
 * 代价可以忽略。</p>
 */
public final class RegistryDump {

    private RegistryDump() {
    }

    public static void write(MinecraftServer server) {
        Set<String> items = new TreeSet<>();
        BuiltInRegistries.ITEM.keySet().forEach(id -> items.add(id.toString()));

        Set<String> blocks = new TreeSet<>();
        BuiltInRegistries.BLOCK.keySet().forEach(id -> blocks.add(id.toString()));

        Set<String> itemTags = new TreeSet<>();
        BuiltInRegistries.ITEM.getTagNames()
                .forEach(tag -> itemTags.add(tag.location().toString()));

        Set<String> blockTags = new TreeSet<>();
        BuiltInRegistries.BLOCK.getTagNames()
                .forEach(tag -> blockTags.add(tag.location().toString()));

        RegistrySnapshot.INSTANCE.restore(items, blocks, itemTags, blockTags);

        Path file = Platforms.get().configDir().resolve("uniyaml/registry.json");
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, RegistrySnapshot.INSTANCE.toJson(), StandardCharsets.UTF_8);
            com.uniyaml.UniYamlCommon.LOGGER.info(
                    "UniYAML: 已导出注册表快照（{} 物品 / {} 方块 / {} 物品标签 / {} 方块标签）→ {}",
                    items.size(), blocks.size(), itemTags.size(), blockTags.size(), file);
        } catch (Exception e) {
            com.uniyaml.UniYamlCommon.LOGGER.warn("UniYAML: 写出注册表快照失败", e);
        }
    }
}
