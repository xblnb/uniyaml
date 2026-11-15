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
            com.uniyaml.UniYamlCommon.LOGGER.info(
                    "UniYAML: 已导出客户端资源清单（纹理/模型/声音）→ {}", file);
        } catch (Exception e) {
            com.uniyaml.UniYamlCommon.LOGGER.warn("UniYAML: 导出客户端资源清单失败", e);
        }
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
