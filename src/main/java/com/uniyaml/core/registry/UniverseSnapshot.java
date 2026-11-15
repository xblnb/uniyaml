package com.uniyaml.core.registry;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * 启动后导出的 {@code universe.json}：动态注册表 id、战利品表原文、进度/函数/结构清单。
 *
 * <p>编辑器用它做跨注册表的补全与引用校验（附魔、属性、效果、伤害类型、生物群系、
 * 结构、进度、函数、战利品表）。文件可能到 MB 级，按 mtime 懒加载。</p>
 */
public final class UniverseSnapshot {

    public static final UniverseSnapshot INSTANCE = new UniverseSnapshot();

    private volatile Map<String, Set<String>> registries = Map.of();
    private volatile Map<String, Set<String>> files = Map.of();
    private volatile Map<String, String> lootTables = Map.of();
    private volatile long loadedMtime = -1;
    private volatile boolean loaded;

    private UniverseSnapshot() {
    }

    public boolean loaded() {
        return loaded;
    }

    public Set<String> ids(String kind) {
        Set<String> registry = registries.get(kind);
        if (registry != null) {
            return registry;
        }
        return files.getOrDefault(kind, Set.of());
    }

    public boolean has(String kind, String id) {
        return ids(kind).contains(id);
    }

    public Set<String> registryKinds() {
        return registries.keySet();
    }

    public Map<String, String> lootTables() {
        return lootTables;
    }

    public String lootTable(String id) {
        return lootTables.get(id);
    }

    public int registryCount() {
        return registries.size();
    }

    public int lootTableCount() {
        return lootTables.size();
    }

    public synchronized void load(Path file) {
        if (file == null || !Files.isRegularFile(file)) {
            return;
        }
        try {
            long mtime = Files.getLastModifiedTime(file).toMillis();
            if (mtime == loadedMtime) {
                return;
            }
            Object parsed = com.uniyaml.core.contract.ContractValidator.read(
                    Files.readString(file, StandardCharsets.UTF_8));
            if (!(parsed instanceof Map<?, ?> root)) {
                return;
            }
            Map<String, Set<String>> newRegistries = new TreeMap<>();
            Map<String, Set<String>> newFiles = new TreeMap<>();
            Map<String, String> newLoot = new LinkedHashMap<>();
            if (root.get("registries") instanceof Map<?, ?> map) {
                map.forEach((key, value) -> newRegistries.put(String.valueOf(key),
                        readSet(value)));
            }
            if (root.get("files") instanceof Map<?, ?> map) {
                map.forEach((key, value) -> newFiles.put(String.valueOf(key),
                        readSet(value)));
            }
            if (root.get("loot_tables") instanceof Map<?, ?> map) {
                map.forEach((key, value) -> {
                    if (value instanceof String text) {
                        newLoot.put(String.valueOf(key), text);
                    }
                });
            }
            registries = Map.copyOf(newRegistries);
            files = Map.copyOf(newFiles);
            lootTables = Map.copyOf(newLoot);
            loadedMtime = mtime;
            loaded = true;
        } catch (Exception ignored) {
            // 快照损坏就当没有，补全退回原版能力
        }
    }

    public void restore(Map<String, Set<String>> registries, Map<String, Set<String>> files,
                        Map<String, String> lootTables) {
        this.registries = Map.copyOf(registries);
        this.files = Map.copyOf(files);
        this.lootTables = Map.copyOf(lootTables);
        this.loaded = true;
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
