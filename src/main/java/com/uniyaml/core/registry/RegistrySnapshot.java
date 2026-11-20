package com.uniyaml.core.registry;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * 注册表快照：服务器启动时把物品/方块/标签的 id 导出成 JSON，供离线校验引用是否存在。
 *
 * <p>这是"数据面做深"的基础设施：KubeJS 写完就交给游戏，只能在加载时报错；
 * 我们有真实注册表快照后，<b>不开游戏也能发现拼错的物品 id</b>。</p>
 */
public final class RegistrySnapshot {

    public static final RegistrySnapshot INSTANCE = new RegistrySnapshot();

    private volatile Set<String> items = Set.of();
    private volatile Set<String> blocks = Set.of();
    private volatile Set<String> fluids = Set.of();
    private volatile Set<String> itemTags = Set.of();
    private volatile Set<String> blockTags = Set.of();
    private volatile Map<String, List<String>> itemTagContents = Map.of();
    private volatile Map<String, List<String>> blockTagContents = Map.of();
    private volatile boolean loaded;

    private RegistrySnapshot() {
    }

    public boolean loaded() {
        return loaded;
    }

    public Set<String> items() {
        return items;
    }

    public Set<String> blocks() {
        return blocks;
    }

    public boolean hasItem(String id) {
        return items.contains(id);
    }

    public boolean hasBlock(String id) {
        return blocks.contains(id);
    }

    public boolean hasItemTag(String id) {
        return itemTags.contains(stripHash(id));
    }

    /** 标签内容（生成器 for_each 的数据源）；快照没记录时返回空。 */
    public List<String> tagItems(String id) {
        return itemTagContents.getOrDefault(stripHash(id), List.of());
    }

    /** 包含该物品的标签（用于 Hover 用途提示）。 */
    public List<String> itemTagsContaining(String item) {
        List<String> result = new ArrayList<>();
        for (Map.Entry<String, List<String>> entry : itemTagContents.entrySet()) {
            if (entry.getValue().contains(item)) {
                result.add(entry.getKey());
            }
        }
        return result;
    }

    public List<String> tagBlocks(String id) {
        return blockTagContents.getOrDefault(stripHash(id), List.of());
    }

    public boolean hasBlockTag(String id) {
        return blockTags.contains(stripHash(id));
    }

    public Set<String> fluids() {
        return fluids;
    }

    public boolean hasFluid(String id) {
        return fluids.contains(id);
    }

    public Set<String> itemTags() {
        return itemTags;
    }

    public Set<String> blockTags() {
        return blockTags;
    }

    public int size() {
        return items.size() + blocks.size() + fluids.size() + itemTags.size() + blockTags.size();
    }

    public void restore(Set<String> items, Set<String> blocks, Set<String> itemTags, Set<String> blockTags) {
        this.items = Set.copyOf(items);
        this.blocks = Set.copyOf(blocks);
        this.itemTags = Set.copyOf(itemTags);
        this.blockTags = Set.copyOf(blockTags);
        this.itemTagContents = Map.of();
        this.blockTagContents = Map.of();
        this.loaded = true;
    }

    public void restoreFluids(Set<String> fluids) {
        this.fluids = Set.copyOf(fluids);
    }

    public void restoreTagContents(Map<String, List<String>> items, Map<String, List<String>> blocks) {
        this.itemTagContents = Map.copyOf(items);
        this.blockTagContents = Map.copyOf(blocks);
    }

    public void clear() {
        this.items = Set.of();
        this.blocks = Set.of();
        this.fluids = Set.of();
        this.itemTags = Set.of();
        this.blockTags = Set.of();
        this.loaded = false;
    }

    public String toJson() {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("items", new TreeSet<>(items));
        root.put("blocks", new TreeSet<>(blocks));
        root.put("fluids", new TreeSet<>(fluids));
        root.put("itemTags", new TreeSet<>(itemTags));
        root.put("itemTagContents", itemTagContents);
        root.put("blockTagContents", blockTagContents);
        root.put("blockTags", new TreeSet<>(blockTags));
        return com.uniyaml.core.JsonCanonical.write(root) + "\n";
    }

    public static RegistrySnapshot fromJson(String json) {
        RegistrySnapshot snapshot = new RegistrySnapshot();
        Object parsed = com.uniyaml.core.contract.ContractValidator.read(json);
        if (parsed instanceof Map<?, ?> map) {
            snapshot.restore(readSet(map.get("items")), readSet(map.get("blocks")),
                    readSet(map.get("itemTags")), readSet(map.get("blockTags")));
            snapshot.restoreFluids(readSet(map.get("fluids")));
            snapshot.restoreTagContents(readMap(map.get("itemTagContents")),
                    readMap(map.get("blockTagContents")));
        }
        return snapshot;
    }

    public void load(Path file) {
        try {
            if (file != null && Files.isRegularFile(file)) {
                RegistrySnapshot other = fromJson(Files.readString(file, StandardCharsets.UTF_8));
                restore(other.items, other.blocks, other.itemTags, other.blockTags);
                restoreFluids(other.fluids);
                restoreTagContents(other.itemTagContents, other.blockTagContents);
            }
        } catch (Exception e) {
            clear();
        }
    }

    private static Map<String, List<String>> readMap(Object value) {
        Map<String, List<String>> result = new LinkedHashMap<>();
        if (value instanceof Map<?, ?> map) {
            map.forEach((key, list) -> result.put(String.valueOf(key),
                    new ArrayList<>(readSet(list))));
        }
        return result;
    }

    private static Set<String> readSet(Object value) {
        Set<String> result = new TreeSet<>();
        if (value instanceof Iterable<?> items) {
            for (Object item : items) {
                if (item instanceof String text) {
                    result.add(text);
                }
            }
        }
        return result;
    }

    private static String stripHash(String id) {
        return id.startsWith("#") ? id.substring(1) : id;
    }
}
