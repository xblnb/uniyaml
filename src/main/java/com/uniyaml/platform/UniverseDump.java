package com.uniyaml.platform;

import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.Resource;

/**
 * 启动后把"目前没利用的动态注册表/数据包内容"导出成一个 {@code universe.json}。
 *
 * <p>包含：所有动态注册表 id（附魔、属性、效果、伤害类型、生物群系、结构、维度…）、
 * 战利品表原文（供真正修改已有表）、进度/函数 id 清单、模组与版本元信息。</p>
 *
 * <p>只写一个文件，编辑器一次加载；体积可能到 MB 级，启动时写一次。</p>
 */
public final class UniverseDump {

    private UniverseDump() {
    }

    public static void write(MinecraftServer server) {
        Map<String, Object> root = new LinkedHashMap<>();
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("minecraft", server.getServerVersion());
        meta.put("loader", Platforms.get().loaderId());
        meta.put("exported_at", System.currentTimeMillis());
        meta.put("mods", Platforms.get().modSignature());
        root.put("meta", meta);

        Map<String, Object> registries = new TreeMap<>();
        try {
            server.registryAccess().registries().forEach(entry -> {
                String kind = entry.key().location().getPath();
                Set<String> ids = new TreeSet<>();
                entry.value().keySet().forEach(id -> ids.add(id.toString()));
                registries.put(kind, ids);
            });
        } catch (Exception e) {
            com.uniyaml.UniYamlCommon.LOGGER.warn("UniYAML: 导出动态注册表失败", e);
        }
        root.put("registries", registries);

        Map<String, Object> files = new TreeMap<>();
        Map<String, Object> lootTables = new TreeMap<>();
        try {
            collect(server, "advancement", ".json", "advancement", files);
            collect(server, "function", ".mcfunction", "function", files);
            collect(server, "structure", ".nbt", "structure", files);
            collectLootTables(server, lootTables);
        } catch (Exception e) {
            com.uniyaml.UniYamlCommon.LOGGER.warn("UniYAML: 导出数据包清单失败", e);
        }
        root.put("files", files);
        root.put("loot_tables", lootTables);

        Path file = Platforms.get().configDir().resolve("uniyaml/universe.json");
        String previous = readMods(file);
        String current = String.valueOf(meta.get("mods"));
        if (!previous.isBlank() && !current.isBlank() && !previous.equals(current)) {
            com.uniyaml.UniYamlCommon.LOGGER.warn(
                    "UniYAML: 检测到模组列表变化，已刷新 universe.json（编辑器请重新读快照）");
        }
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, com.uniyaml.core.JsonCanonical.write(root) + "\n",
                    StandardCharsets.UTF_8);
            com.uniyaml.UniYamlCommon.LOGGER.info(
                    "UniYAML: 已导出 universe.json（{} 个注册表 / {} 张战利品表）→ {}",
                    registries.size(), lootTables.size(), file);
        } catch (Exception e) {
            com.uniyaml.UniYamlCommon.LOGGER.warn("UniYAML: 写出 universe.json 失败", e);
        }
    }

    private static String readMods(Path file) {
        try {
            if (!Files.isRegularFile(file)) {
                return "";
            }
            Object parsed = com.uniyaml.core.contract.ContractValidator.read(
                    Files.readString(file, StandardCharsets.UTF_8));
            if (parsed instanceof Map<?, ?> root && root.get("meta") instanceof Map<?, ?> meta
                    && meta.get("mods") instanceof String value) {
                return value;
            }
        } catch (Exception ignored) {
            // 旧文件损坏就当没有
        }
        return "";
    }

    private static void collect(MinecraftServer server, String directory, String suffix,
                                String kind, Map<String, Object> files) {
        Set<String> ids = new TreeSet<>();
        Map<ResourceLocation, Resource> found = server.getResourceManager()
                .listResources(directory, id -> id.getPath().endsWith(suffix));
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
        files.put(kind, ids);
    }

    private static void collectLootTables(MinecraftServer server, Map<String, Object> tables) {
        Map<ResourceLocation, Resource> found = server.getResourceManager()
                .listResources("loot_table", id -> id.getPath().endsWith(".json"));
        for (Map.Entry<ResourceLocation, Resource> entry : found.entrySet()) {
            ResourceLocation id = entry.getKey();
            String path = id.getPath();
            if (path.startsWith("loot_table/")) {
                path = path.substring("loot_table/".length());
            }
            if (path.endsWith(".json")) {
                path = path.substring(0, path.length() - 5);
            }
            try (Reader reader = entry.getValue().openAsReader()) {
                StringBuilder text = new StringBuilder();
                char[] buffer = new char[8192];
                int read;
                while ((read = reader.read(buffer)) >= 0) {
                    text.append(buffer, 0, read);
                }
                tables.put(id.getNamespace() + ":" + path, text.toString());
            } catch (Exception ignored) {
                // 单张表读失败不影响其它
            }
        }
    }

    /** 读回来用的类型（LSP/CLI 共用）。 */
    public record Snapshot(Map<String, Set<String>> registries,
                           Map<String, Set<String>> files,
                           Map<String, String> lootTables) {
    }

    public static Snapshot read(Path path) {
        Map<String, Set<String>> registries = new TreeMap<>();
        Map<String, Set<String>> files = new TreeMap<>();
        Map<String, String> lootTables = new TreeMap<>();
        try {
            Object parsed = com.uniyaml.core.contract.ContractValidator.read(
                    Files.readString(path, StandardCharsets.UTF_8));
            if (parsed instanceof Map<?, ?> root) {
                if (root.get("registries") instanceof Map<?, ?> map) {
                    map.forEach((key, value) -> registries.put(String.valueOf(key),
                            readSet(value)));
                }
                if (root.get("files") instanceof Map<?, ?> map) {
                    map.forEach((key, value) -> files.put(String.valueOf(key),
                            readSet(value)));
                }
                if (root.get("loot_tables") instanceof Map<?, ?> map) {
                    map.forEach((key, value) -> {
                        if (value instanceof String text) {
                            lootTables.put(String.valueOf(key), text);
                        }
                    });
                }
            }
        } catch (Exception ignored) {
            // 没有快照就空着
        }
        return new Snapshot(registries, files, lootTables);
    }

    private static Set<String> readSet(Object value) {
        Set<String> result = new TreeSet<>();
        if (value instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof String text) {
                    result.add(text);
                }
            }
        }
        return result;
    }
}
