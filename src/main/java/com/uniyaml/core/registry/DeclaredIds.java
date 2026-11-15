package com.uniyaml.core.registry;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import com.uniyaml.core.YamlEntry;
import com.uniyaml.core.YamlMap;
import com.uniyaml.core.YamlNode;
import com.uniyaml.core.YamlSeq;

/**
 * 脚本里<b>声明</b>的 id：items / blocks / tags / datapack 里写的标签。
 *
 * <p>为什么需要它：注册表快照来自<b>上一次</b>服务端启动，脚本刚声明的物品、刚写的标签
 * 还不在快照里。只看快照就会对"自己声明、自己引用"报 UY040/UY041——这是误报，
 * 用户的要求是"绝对不能给错误的提示"。</p>
 *
 * <p>三个使用方都先扫描再编译：脚本重载（ScriptManager）、离线 lint（LintMain）、
 * 编辑器（LSP 扫描脚本目录，并把当前文档的未保存内容并进来）。</p>
 */
public final class DeclaredIds {

    public static final DeclaredIds INSTANCE = new DeclaredIds();

    private volatile Set<String> items = Set.of();
    private volatile Set<String> blocks = Set.of();
    private volatile Set<String> tags = Set.of();

    private DeclaredIds() {
    }

    public boolean knownItem(String id) {
        return items.contains(id) || blocks.contains(id);
    }

    public boolean knownBlock(String id) {
        return blocks.contains(id);
    }

    /** 标签 id 不带 {@code #}。 */
    public boolean knownTag(String id) {
        return tags.contains(stripHash(id));
    }

    public Set<String> items() {
        return items;
    }

    public Set<String> blocks() {
        return blocks;
    }

    public Set<String> tags() {
        return tags;
    }

    public void clear() {
        items = Set.of();
        blocks = Set.of();
        tags = Set.of();
    }

    /** 用已经扫描好的集合整体替换（编辑器每次重新发布诊断时用）。 */
    public void replace(Set<String> items, Set<String> blocks, Set<String> tags) {
        this.items = Set.copyOf(items);
        this.blocks = Set.copyOf(blocks);
        this.tags = Set.copyOf(tags);
    }

    /** 从一份脚本的根节点收集声明（可多次调用，累加）。 */
    public synchronized void addFrom(YamlMap root) {
        Set<String> newItems = new LinkedHashSet<>(items);
        Set<String> newBlocks = new LinkedHashSet<>(blocks);
        Set<String> newTags = new LinkedHashSet<>(tags);

        for (YamlEntry entry : root.entries()) {
            switch (entry.key()) {
                case "items" -> collectKeys(entry.value(), newItems);
                case "blocks" -> collectKeys(entry.value(), newBlocks);
                case "tags" -> collectTagBlock(entry.value(), newTags);
                case "datapack" -> collectDatapackTags(entry.value(), newTags);
                default -> {
                    // 其它指令不声明 id
                }
            }
        }

        items = Set.copyOf(newItems);
        blocks = Set.copyOf(newBlocks);
        tags = Set.copyOf(newTags);
    }

    private static void collectKeys(YamlNode node, Set<String> into) {
        if (node instanceof YamlMap map) {
            for (YamlEntry entry : map.entries()) {
                if (looksLikeId(entry.key())) {
                    into.add(entry.key());
                }
            }
        }
    }

    /** {@code tags: {item: {c:gems: {...}}, block: {...}}}。 */
    private static void collectTagBlock(YamlNode node, Set<String> into) {
        if (!(node instanceof YamlMap types)) {
            return;
        }
        for (YamlEntry type : types.entries()) {
            if (type.value() instanceof YamlMap entries) {
                for (YamlEntry tag : entries.entries()) {
                    if (looksLikeId(tag.key())) {
                        into.add(tag.key());
                    }
                }
            }
        }
    }

    /** {@code datapack: {"data/<ns>/tags/<type>/<path>.json": ...}}。 */
    private static void collectDatapackTags(YamlNode node, Set<String> into) {
        if (!(node instanceof YamlMap files)) {
            return;
        }
        for (YamlEntry file : files.entries()) {
            String path = file.key();
            if (!path.startsWith("data/") || !path.contains("/tags/") || !path.endsWith(".json")) {
                continue;
            }
            String[] parts = path.split("/");
            if (parts.length < 5 || !"tags".equals(parts[2])) {
                continue;
            }
            StringBuilder name = new StringBuilder();
            for (int i = 4; i < parts.length; i++) {
                if (i > 4) {
                    name.append('/');
                }
                name.append(parts[i]);
            }
            String id = parts[1] + ":" + name.substring(0, name.length() - ".json".length());
            into.add(id);
        }
    }

    private static boolean looksLikeId(String text) {
        return text.indexOf(':') > 0 && text.indexOf(' ') < 0;
    }

    private static String stripHash(String id) {
        return id.startsWith("#") ? id.substring(1) : id;
    }

    /** 从 YAML 文本里尽力收集（编辑器里当前文档还有未保存内容时用）。 */
    public void addFromText(java.nio.file.Path path, String text) {
        try {
            var read = com.uniyaml.core.YamlReader.read(new com.uniyaml.core.SourceFile(path, text));
            if (read.root() instanceof YamlMap map) {
                addFrom(map);
            }
        } catch (Exception ignored) {
            // 语法错误交给编译器报，这里不添乱
        }
    }

    /** 扫描脚本目录（LSP 启动/保存时刷新用）。 */
    public static Snapshot scan(java.nio.file.Path scriptsDir) {
        Snapshot snapshot = new Snapshot();
        if (scriptsDir == null || !java.nio.file.Files.isDirectory(scriptsDir)) {
            return snapshot;
        }
        try (var walk = java.nio.file.Files.walk(scriptsDir)) {
            List<java.nio.file.Path> files = walk
                    .filter(java.nio.file.Files::isRegularFile)
                    .filter(path -> {
                        String name = path.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
                        return name.endsWith(".yaml") || name.endsWith(".yml");
                    })
                    .sorted()
                    .toList();
            DeclaredIds collected = new DeclaredIds();
            for (java.nio.file.Path file : files) {
                try {
                    collected.addFromText(file, java.nio.file.Files.readString(file,
                            java.nio.charset.StandardCharsets.UTF_8));
                } catch (Exception ignored) {
                    // 读不了/解析失败就跳过
                }
            }
            snapshot.items = collected.items;
            snapshot.blocks = collected.blocks;
            snapshot.tags = collected.tags;
        } catch (Exception ignored) {
            // 目录不可读时返回空集合
        }
        return snapshot;
    }

    public static final class Snapshot {
        private Set<String> items = Set.of();
        private Set<String> blocks = Set.of();
        private Set<String> tags = Set.of();

        public Set<String> items() {
            return items;
        }

        public Set<String> blocks() {
            return blocks;
        }

        public Set<String> tags() {
            return tags;
        }
    }
}
