package com.uniyaml.core.scan;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.stream.Stream;

import com.uniyaml.core.JsonCanonical;

/**
 * 零启动快照：**不运行游戏**，只扫实例目录里的 jar，产出一份"够用"的注册表快照。
 *
 * <p>解决的是这个矛盾：LSP 的补全与引用检查需要 {@code registry.json} 这类快照，
 * 而快照过去只能靠启动一次服务端导出——那和 ProbeJS 的体验没区别。</p>
 *
 * <p>能从 jar 里静态读到什么：</p>
 * <ul>
 *   <li>物品 / 方块 id：{@code assets/<ns>/models/item/*.json}、{@code blockstates/*.json}，
 *       以及语言文件里的 {@code item.<ns>.<path>} / {@code block.<ns>.<path>} 键；</li>
 *   <li>显示名：jar 内的 {@code assets/<ns>/lang/en_us.json} / {@code zh_cn.json}；</li>
 *   <li>标签与内容：{@code data/<ns>/tags/item|block(s)/*.json}（版本两种写法都认）；</li>
 *   <li>动态注册表条目：{@code data/<ns>/enchantment/}、{@code damage_type/}、
 *       {@code worldgen/biome/}、{@code worldgen/structure/}、{@code dimension/}。</li>
 * </ul>
 *
 * <p><b>读不到</b>的是那些写在代码里的注册表（属性、状态效果、药水、音效等），
 * 以及 codec 才能真正判定的契约——这些仍需启动一次游戏。所以本类是"零启动兜底"，
 * 不是替代品。</p>
 */
public final class InstanceScan {

    /** 扫描结果：字段与 {@code registry.json} / {@code names.*.json} / {@code universe.json} 一一对应。 */
    public record Result(Set<String> items, Set<String> blocks, Set<String> fluids,
                         Set<String> itemTags, Set<String> blockTags,
                         Map<String, List<String>> itemTagContents,
                         Map<String, List<String>> blockTagContents,
                         Map<String, String> namesEn, Map<String, String> namesZh,
                         Map<String, List<String>> universe, int jars, List<String> notes) {
    }

    private InstanceScan() {
    }

    /** 扫整个实例：{@code mods/*.jar} + {@code versions/<v>/<v>.jar} 里最大的那个。 */
    public static Result scan(Path instanceDir) {
        return scan(instanceDir, findVanillaJar(instanceDir));
    }

    public static Result scan(Path instanceDir, Path vanillaJar) {
        List<Path> jars = new ArrayList<>();
        if (vanillaJar != null && Files.isRegularFile(vanillaJar)) {
            jars.add(vanillaJar);
        }
        Path mods = instanceDir.resolve("mods");
        if (Files.isDirectory(mods)) {
            try (Stream<Path> stream = Files.list(mods)) {
                stream.filter(path -> path.toString().endsWith(".jar"))
                        .filter(path -> !path.getFileName().toString().contains("-sources"))
                        .sorted()
                        .forEach(jars::add);
            } catch (IOException ignored) {
                // 目录读不了就只扫原版
            }
        }

        Set<String> items = new TreeSet<>();
        Set<String> blocks = new TreeSet<>();
        Set<String> fluids = new TreeSet<>();
        Map<String, String> namesEn = new TreeMap<>();
        Map<String, String> namesZh = new TreeMap<>();
        // 标签：先收集"原始"内容（可能含 #tag 引用），最后展开
        Map<String, List<String>> rawItemTags = new TreeMap<>();
        Map<String, List<String>> rawBlockTags = new TreeMap<>();
        Map<String, List<String>> universe = new TreeMap<>();
        List<String> notes = new ArrayList<>();
        int scanned = 0;

        List<Path> tagJson = new ArrayList<>();
        for (Path jar : jars) {
            try (ZipFile zip = new ZipFile(jar.toFile())) {
                scanned++;
                var entries = zip.entries();
                while (entries.hasMoreElements()) {
                    ZipEntry entry = entries.nextElement();
                    if (entry.isDirectory()) {
                        continue;
                    }
                    String name = entry.getName();
                    try {
                        if (name.startsWith("assets/") && name.endsWith(".json")) {
                            readAsset(zip, entry, items, blocks, namesEn, namesZh);
                        } else if (name.startsWith("data/") && name.endsWith(".json")) {
                            readData(entry.getName(), readJson(zip.getInputStream(entry)),
                                    rawItemTags, rawBlockTags, universe, tagJson);
                        }
                    } catch (Exception ignored) {
                        // 单个坏条目不影响整体扫描
                    }
                }
            } catch (Exception e) {
                notes.add("跳过 " + jar.getFileName() + "（" + e.getClass().getSimpleName() + "）");
            }
        }

        // 标签里出现的 id 也是物品/方块（mod 不一定给每个物品建模型）
        Map<String, List<String>> itemTagContents = expand(rawItemTags, rawItemTags);
        Map<String, List<String>> blockTagContents = expand(rawBlockTags, rawBlockTags);
        itemTagContents.values().forEach(list -> list.forEach(id -> {
            if (!id.startsWith("#")) {
                items.add(id);
            }
        }));
        blockTagContents.values().forEach(list -> list.forEach(id -> {
            if (!id.startsWith("#")) {
                blocks.add(id);
            }
        }));


        // 只保留真实存在的 id 的名字（lang 里还有 po​tion.effect.* 这类非物品键）
        namesEn.keySet().retainAll(union(items, blocks));
        namesZh.keySet().retainAll(union(items, blocks));

        return new Result(items, blocks, fluids,
                new TreeSet<>(itemTagContents.keySet()), new TreeSet<>(blockTagContents.keySet()),
                itemTagContents, blockTagContents, namesEn, namesZh, universe, scanned, notes);
    }

    // ---------------------------------------------------------------- 条目解析

    private static void readAsset(ZipFile zip, ZipEntry entry, Set<String> items, Set<String> blocks,
                                  Map<String, String> namesEn, Map<String, String> namesZh)
            throws IOException {
        String name = entry.getName();
        // assets/<ns>/models/item/<path>.json
        if (name.endsWith(".json") && name.contains("/models/item/")) {
            items.add(idFrom(name, "/models/item/"));
            return;
        }
        if (name.endsWith(".json") && name.contains("/blockstates/")) {
            blocks.add(idFrom(name, "/blockstates/"));
            return;
        }
        if (name.endsWith("/lang/en_us.json") || name.endsWith("/lang/zh_cn.json")) {
            Object parsed = readJson(zip.getInputStream(entry));
            if (!(parsed instanceof Map<?, ?> map)) {
                return;
            }
            boolean english = name.endsWith("en_us.json");
            Map<String, String> target = english ? namesEn : namesZh;
            for (Map.Entry<?, ?> pair : map.entrySet()) {
                String key = String.valueOf(pair.getKey());
                String value = String.valueOf(pair.getValue());
                int firstDot = key.indexOf('.');
                int lastDot = key.lastIndexOf('.');
                if (firstDot < 0 || lastDot <= firstDot) {
                    continue;
                }
                String kind = key.substring(0, firstDot);
                String id = key.substring(firstDot + 1, lastDot) + ":" + key.substring(lastDot + 1);
                if (kind.equals("item") || kind.equals("block")) {
                    target.putIfAbsent(id, value);
                }
            }
        }
    }

    private static void readData(String name, Object parsed, Map<String, List<String>> rawItemTags,
                                 Map<String, List<String>> rawBlockTags,
                                 Map<String, List<String>> universe, List<Path> tagJson) {
        // data/<ns>/tags/(item|items|block|blocks)/<path>.json
        if (name.contains("/tags/")) {
            int idx = name.indexOf("/tags/");
            String namespace = name.substring("data/".length(), idx);
            String rest = name.substring(idx + "/tags/".length());
            int slash = rest.indexOf('/');
            if (slash <= 0) {
                return;
            }
            String kind = rest.substring(0, slash);
            String path = rest.substring(slash + 1);
            if (path.endsWith(".json")) {
                path = path.substring(0, path.length() - 5);
            }
            String tagId = namespace + ":" + path;
            List<String> values = tagValues(parsed);
            if (values.isEmpty()) {
                return;
            }
            if (kind.equals("item") || kind.equals("items")) {
                rawItemTags.put(tagId, values);
            } else if (kind.equals("block") || kind.equals("blocks")) {
                rawBlockTags.put(tagId, values);
            }
            return;
        }
        for (String kind : List.of("enchantment", "damage_type", "dimension")) {
            if (name.contains("/" + kind + "/")) {
                universe.computeIfAbsent(kind, key -> new ArrayList<>()).add(idFrom(name, "/" + kind + "/"));
                return;
            }
        }
        for (String kind : List.of("biome", "structure")) {
            if (name.contains("/worldgen/" + kind + "/")) {
                universe.computeIfAbsent(kind, key -> new ArrayList<>())
                        .add(idFrom(name, "/worldgen/" + kind + "/"));
                return;
            }
        }
    }

    private static List<String> tagValues(Object parsed) {
        List<String> values = new ArrayList<>();
        Object raw = parsed;
        if (parsed instanceof Map<?, ?> map) {
            raw = map.get("values");
        }
        if (raw instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof String text) {
                    values.add(text);
                } else if (item instanceof Map<?, ?> map && map.get("id") instanceof String text) {
                    values.add(text);
                }
            }
        }
        return values;
    }

    /** 展开嵌套标签（{@code #other_tag}），带环检测；未知引用原样留下。 */
    private static Map<String, List<String>> expand(Map<String, List<String>> raw,
                                                    Map<String, List<String>> all) {
        Map<String, List<String>> result = new TreeMap<>();
        for (String tag : raw.keySet()) {
            Set<String> flat = new LinkedHashSet<>();
            flatten(tag, all, flat, new LinkedHashSet<>());
            result.put(tag, new ArrayList<>(flat));
        }
        return result;
    }

    private static void flatten(String tag, Map<String, List<String>> all, Set<String> out,
                                Set<String> visiting) {
        if (!visiting.add(tag)) {
            return;
        }
        List<String> values = all.get(tag);
        if (values == null) {
            return;
        }
        for (String value : values) {
            if (value.startsWith("#")) {
                flatten(value.substring(1), all, out, visiting);
            } else {
                out.add(value);
            }
        }
        visiting.remove(tag);
    }

    /** {@code <root>/<ns>/<marker>/<path>.json} → {@code ns:path}。 */
    private static String idFrom(String name, String marker) {
        int index = name.indexOf(marker);
        String[] head = name.substring(0, index).split("/");
        String namespace = head.length > 1 ? head[1] : "minecraft";
        String path = name.substring(index + marker.length());
        if (path.endsWith(".json")) {
            path = path.substring(0, path.length() - 5);
        }
        return namespace + ":" + path;
    }

    private static Object readJson(InputStream stream) throws IOException {
        String text = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        return com.uniyaml.core.contract.ContractValidator.read(text);
    }

    // ---------------------------------------------------------------- 落盘

    /**
     * 目标目录里是否已有一份"跑过游戏"的真实快照。
     *
     * <p>判据是 {@code universe.json} 的 {@code meta.loader}：运行时导出写的是加载器名，
     * 扫描写的是 {@code scan}。用内容判断比用辅助文件可靠——辅助文件会被上一次扫描留下。</p>
     */
    public static boolean hasRuntimeSnapshot(Path configDir) {
        Path universe = configDir.resolve("universe.json");
        if (Files.isRegularFile(universe)) {
            try {
                Object parsed = com.uniyaml.core.contract.ContractValidator.read(
                        Files.readString(universe, StandardCharsets.UTF_8));
                if (parsed instanceof Map<?, ?> map && map.get("meta") instanceof Map<?, ?> meta) {
                    return !"scan".equals(String.valueOf(meta.get("loader")));
                }
            } catch (Exception ignored) {
                // 读不出来就按"有真实快照"处理，保守
            }
        }
        return Files.isRegularFile(configDir.resolve("registry.json"));
    }

    /** 写成与运行时导出完全同名的文件，LSP / CLI 直接就能用。 */
    public static void write(Path configDir, Result result) throws IOException {
        Files.createDirectories(configDir);

        Map<String, Object> registry = new LinkedHashMap<>();
        registry.put("items", result.items());
        registry.put("blocks", result.blocks());
        registry.put("fluids", result.fluids());
        registry.put("itemTags", result.itemTags());
        registry.put("itemTagContents", result.itemTagContents());
        registry.put("blockTagContents", result.blockTagContents());
        registry.put("blockTags", result.blockTags());
        Files.writeString(configDir.resolve("registry.json"),
                JsonCanonical.write(registry) + "\n", StandardCharsets.UTF_8);

        writeNames(configDir, "en_us", result.namesEn());
        writeNames(configDir, "zh_cn", result.namesZh());

        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("minecraft", "?");
        meta.put("loader", "scan");
        meta.put("exported_at", System.currentTimeMillis());
        meta.put("mods", "scanned " + result.jars() + " jars");

        Map<String, Object> root = new LinkedHashMap<>();
        root.put("meta", meta);
        root.put("registries", new TreeMap<>(result.universe()));
        root.put("files", Map.of());
        root.put("loot_tables", Map.of());
        Files.writeString(configDir.resolve("universe.json"),
                JsonCanonical.write(root) + "\n", StandardCharsets.UTF_8);

        Files.writeString(configDir.resolve("scan.txt"),
                "由 UniYAML 零启动扫描生成（" + result.jars() + " 个 jar）。\n"
                        + "物品 " + result.items().size() + "、方块 " + result.blocks().size()
                        + "、物品标签 " + result.itemTags().size() + "、方块标签 " + result.blockTags().size()
                        + "。\n契约与代码侧注册表（属性/效果/音效）仍需启动一次游戏。\n",
                StandardCharsets.UTF_8);
    }

    private static void writeNames(Path configDir, String locale, Map<String, String> names)
            throws IOException {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("locale", locale);
        root.put("names", names);
        root.put("fluids", Map.of());
        Files.writeString(configDir.resolve("names." + locale + ".json"),
                JsonCanonical.write(root) + "\n", StandardCharsets.UTF_8);
    }

    private static Path findVanillaJar(Path instanceDir) {
        Path versions = instanceDir.resolve("versions");
        if (!Files.isDirectory(versions)) {
            return null;
        }
        try (Stream<Path> dirs = Files.list(versions)) {
            return dirs.map(dir -> dir.resolve(dir.getFileName() + ".jar"))
                    .filter(Files::isRegularFile)
                    .max((a, b) -> Long.compare(size(a), size(b)))
                    .orElse(null);
        } catch (IOException e) {
            return null;
        }
    }

    private static Set<String> union(Set<String> a, Set<String> b) {
        Set<String> all = new LinkedHashSet<>(a);
        all.addAll(b);
        return all;
    }

    private static long size(Path path) {
        try {
            return Files.size(path);
        } catch (IOException e) {
            return 0;
        }
    }
}
