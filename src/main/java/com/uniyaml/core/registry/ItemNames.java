package com.uniyaml.core.registry;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * 物品 id → 游戏内显示名。
 *
 * <p>数据来自 {@code config/uniyaml/names*.json}：服务端导出英文名（<code>names.json</code>），
 * 客户端按自己的语言导出本地化名称（<code>names.zh_cn.json</code>）。编辑器用后者的优先级更高，
 * 这样小白能按"玻璃"找到 <code>minecraft:glass</code>，而不用背 id。</p>
 */
public final class ItemNames {

    public static final ItemNames INSTANCE = new ItemNames();

    private volatile Map<String, String> names = Map.of();
    private volatile Map<String, String> fluids = Map.of();
    private final Map<Path, Long> mtimes = new java.util.HashMap<>();
    /** 游戏语言：优先用这个语言的 names 文件（没有则回退到其它）。 */
    private volatile String preferred = "";

    private ItemNames() {
    }

    public Map<String, String> all() {
        return names;
    }

    public String nameOf(String id) {
        return names.get(id);
    }

    public String fluidNameOf(String id) {
        return fluids.get(id);
    }

    /** 配置目录里任意 names*.json 变了才重读（编辑器每次发布前调用）。 */
    /** 游戏语言（{@code zh_cn} / {@code en_us}）：该语言的 names 文件优先，其余兜底。 */
    public synchronized void setPreferredLanguage(String language) {
        this.preferred = language == null ? "" : language.trim().toLowerCase(java.util.Locale.ROOT);
    }

    private boolean preferredMatches(String fileName) {
        return !preferred.isEmpty() && fileName.equals("names." + preferred + ".json");
    }

    public synchronized void loadIfChanged(Path configDir) {
        if (configDir == null || !Files.isDirectory(configDir)) {
            return;
        }
        Map<String, String> mergedNames = new LinkedHashMap<>();
        Map<String, String> mergedFluids = new LinkedHashMap<>();
        boolean changed = false;
        try (var stream = Files.list(configDir)) {
            var files = stream
                    .filter(path -> {
                        String name = path.getFileName().toString();
                        return name.startsWith("names") && name.endsWith(".json");
                    })
                    // 选中的语言排最后：后读的覆盖前面的，缺的条目仍由其它语言兜底
                    .sorted((a, b) -> {
                        boolean pa = preferredMatches(a.getFileName().toString());
                        boolean pb = preferredMatches(b.getFileName().toString());
                        if (pa != pb) {
                            return pa ? 1 : -1;
                        }
                        return a.getFileName().toString()
                                .compareTo(b.getFileName().toString());
                    })
                    .toList();
            for (Path file : files) {
                long mtime = Files.getLastModifiedTime(file).toMillis();
                if (!Long.valueOf(mtime).equals(mtimes.get(file))) {
                    mtimes.put(file, mtime);
                    changed = true;
                }
                Dump dump = read(file);
                mergedNames.putAll(dump.names());
                mergedFluids.putAll(dump.fluids());
            }
        } catch (Exception ignored) {
            // 读不了就当没有名称；不影响 id 补全
        }
        if (changed || names.isEmpty()) {
            names = Map.copyOf(mergedNames);
            fluids = Map.copyOf(mergedFluids);
        }
    }

    private record Dump(Map<String, String> names, Map<String, String> fluids) {
    }

    private static Dump read(Path file) {
        Map<String, String> names = new TreeMap<>();
        Map<String, String> fluids = new TreeMap<>();
        try {
            Object parsed = com.uniyaml.core.contract.ContractValidator.read(
                    Files.readString(file, StandardCharsets.UTF_8));
            if (!(parsed instanceof Map<?, ?> map)) {
                return new Dump(names, fluids);
            }
            collect(map.get("names"), names);
            collect(map.get("fluids"), fluids);
            if (!map.containsKey("names")) {
                collect(map, names);
            }
        } catch (Exception ignored) {
            // 格式不对就跳过这个文件
        }
        return new Dump(names, fluids);
    }

    private static void collect(Object node, Map<String, String> into) {
        if (!(node instanceof Map<?, ?> entries)) {
            return;
        }
        entries.forEach((key, value) -> {
            if (key instanceof String id && value instanceof String name) {
                into.put(id, name);
            }
        });
    }

    public int size() {
        return names.size();
    }
}
