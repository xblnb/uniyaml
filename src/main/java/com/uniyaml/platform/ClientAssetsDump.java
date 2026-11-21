package com.uniyaml.platform;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;

/**
 * 客户端资源清单：纹理、模型、声音 id，写到 {@code config/uniyaml/client.json}。
 *
 * <p>只在客户端启动时导出；编辑器用它补全 {@code texture:}/{@code model:}，
 * 并在资源不存在时提示。</p>
 */
public final class ClientAssetsDump {

    private ClientAssetsDump() {
    }

    public static void write(Path configDir) {
        try {
            ResourceManager manager = Minecraft.getInstance().getResourceManager();
            Map<String, Object> root = new LinkedHashMap<>();
            root.put("textures", collect(manager, "textures", ".png"));
            root.put("models", collect(manager, "models", ".json"));
            root.put("sounds", collect(manager, "sounds", ".ogg"));
            Path file = configDir.resolve("client.json");
            Files.createDirectories(configDir);
            Files.writeString(file, com.uniyaml.core.JsonCanonical.write(root) + "\n",
                    StandardCharsets.UTF_8);
            writeIcons(manager, configDir.resolve("icons"));
            com.uniyaml.UniYamlCommon.LOGGER.info(
                    "UniYAML: 已导出客户端资源清单（纹理/模型/声音）→ {}", file);
        } catch (Exception e) {
            com.uniyaml.UniYamlCommon.LOGGER.warn("UniYAML: 导出客户端资源清单失败", e);
        }
    }

    /** 把物品/方块贴图复制到本地 icons/；只写本机，不进 jar。 */
    private static void writeIcons(ResourceManager manager, Path iconsDir) {
        Map<ResourceLocation, Resource> found = manager.listResources("textures",
                id -> (id.getPath().startsWith("textures/item/")
                        || id.getPath().startsWith("textures/block/"))
                        && id.getPath().endsWith(".png"));
        int written = 0;
        for (Map.Entry<ResourceLocation, Resource> entry : found.entrySet()) {
            ResourceLocation id = entry.getKey();
            String relative = id.getPath().substring("textures/".length());
            Path target = iconsDir.resolve(id.getNamespace()).resolve(relative);
            try {
                long size = entry.getValue().open().available();
                if (Files.isRegularFile(target) && Files.size(target) == size) {
                    continue;
                }
                Files.createDirectories(target.getParent());
                try (var stream = entry.getValue().open()) {
                    Files.copy(stream, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
                written++;
            } catch (Exception ignored) {
                // 单个贴图失败不影响其他图标
            }
        }
        com.uniyaml.UniYamlCommon.LOGGER.info("UniYAML: 已导出 {} 张本地物品/方块贴图到 {}",
                written, iconsDir);
    }

    private static Set<String> collect(ResourceManager manager, String directory, String suffix) {
        Set<String> ids = new TreeSet<>();
        Map<ResourceLocation, Resource> found = manager.listResources(directory,
                id -> id.getPath().endsWith(suffix));
        found.keySet().forEach(id -> {
            String path = id.getPath();
            String prefix = directory + "/";
            if (path.startsWith(prefix)) {
                path = path.substring(prefix.length());
            }
            if (path.endsWith(suffix)) {
                path = path.substring(0, path.length() - suffix.length());
            }
            ids.add(id.getNamespace() + ":" + path);
        });
        return ids;
    }
}
