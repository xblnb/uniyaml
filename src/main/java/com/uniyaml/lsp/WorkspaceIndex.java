package com.uniyaml.lsp;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import com.uniyaml.core.SourceFile;
import com.uniyaml.core.SourceSpan;
import com.uniyaml.core.YamlEntry;
import com.uniyaml.core.YamlMap;
import com.uniyaml.core.YamlNode;
import com.uniyaml.core.YamlReader;
import com.uniyaml.core.YamlSeq;

/**
 * 工作区符号索引：脚本里声明的配方/物品/方块/进度/战利品表/标签 id。
 * 被 definition、workspace symbol、rename 校验共用。
 */
public final class WorkspaceIndex {

    public static final WorkspaceIndex INSTANCE = new WorkspaceIndex();

    public record Declaration(String id, Path file, SourceSpan keySpan, String kind) {
    }

    private volatile Map<String, List<Declaration>> byId = Map.of();
    private volatile long refreshedAt;

    private WorkspaceIndex() {
    }

    public void refresh(Path scripts) {
        Map<String, List<Declaration>> result = new TreeMap<>();
        if (scripts != null && Files.isDirectory(scripts)) {
            List<Path> files = new ArrayList<>();
            try (var stream = Files.walk(scripts, 6)) {
                stream.filter(path -> path.toString().endsWith(".yaml")
                                || path.toString().endsWith(".yml"))
                        .limit(500)
                        .forEach(files::add);
            } catch (Exception ignored) {
                // 扫描失败就保留旧索引
                return;
            }
            for (Path file : files) {
                String text;
                try {
                    text = Files.readString(file, StandardCharsets.UTF_8);
                } catch (Exception ignored) {
                    continue;
                }
                scanFile(file, text, result);
            }
        }
        byId = result;
        refreshedAt = System.currentTimeMillis();
    }

    public List<Declaration> declarations(String id) {
        return byId.getOrDefault(id, List.of());
    }

    public Map<String, List<Declaration>> all() {
        return byId;
    }

    public long refreshedAt() {
        return refreshedAt;
    }

    private static void scanFile(Path file, String text,
                                 Map<String, List<Declaration>> result) {
        YamlNode root;
        try {
            root = YamlReader.read(new SourceFile(file, text)).root();
        } catch (Exception e) {
            return;
        }
        if (!(root instanceof YamlMap map)) {
            return;
        }
        for (YamlEntry entry : map.entries()) {
            switch (entry.key()) {
                case "recipes" -> addChildren(entry, "recipe", result);
                case "items" -> addChildren(entry, "item", result);
                case "blocks" -> addChildren(entry, "block", result);
                case "advancement" -> addChildren(entry, "advancement", result);
                case "loot" -> addLoot(entry, result);
                case "tags" -> addTags(entry, result);
                default -> {
                }
            }
        }
    }

    private static void addChildren(YamlEntry entry, String kind,
                                    Map<String, List<Declaration>> result) {
        if (!(entry.value() instanceof YamlMap children)) {
            return;
        }
        for (YamlEntry child : children.entries()) {
            add(child.key(), child.keySpan(), kind, result);
        }
    }

    private static void addLoot(YamlEntry entry, Map<String, List<Declaration>> result) {
        if (!(entry.value() instanceof YamlMap tables)) {
            return;
        }
        for (YamlEntry table : tables.entries()) {
            if (table.key().equals("modify") && table.value() instanceof YamlMap targets) {
                for (YamlEntry target : targets.entries()) {
                    add(target.key(), target.keySpan(), "loot_table", result);
                }
            } else {
                add(table.key(), table.keySpan(), "loot_table", result);
            }
        }
    }

    private static void addTags(YamlEntry entry, Map<String, List<Declaration>> result) {
        if (!(entry.value() instanceof YamlMap kinds)) {
            return;
        }
        for (YamlEntry kind : kinds.entries()) {
            if (!(kind.value() instanceof YamlMap tags)) {
                continue;
            }
            for (YamlEntry tag : tags.entries()) {
                add("#" + tag.key(), tag.keySpan(), "tag", result);
            }
        }
    }

    private static void add(String id, SourceSpan span, String kind,
                            Map<String, List<Declaration>> result) {
        if (id == null || id.isBlank() || id.startsWith(".")) {
            return;
        }
        result.computeIfAbsent(id, key -> new ArrayList<>())
                .add(new Declaration(id, span.file(), span, kind));
    }

    public static Map<String, Object> location(Declaration declaration) {
        Map<String, Object> start = new LinkedHashMap<>();
        start.put("line", Math.max(0, declaration.keySpan().startLine() - 1));
        start.put("character", Math.max(0, declaration.keySpan().startColumn() - 1));
        Map<String, Object> end = new LinkedHashMap<>();
        end.put("line", Math.max(0, declaration.keySpan().endLine() - 1));
        end.put("character", Math.max(0, declaration.keySpan().endColumn() - 1));
        Map<String, Object> range = new LinkedHashMap<>();
        range.put("start", start);
        range.put("end", end);
        Map<String, Object> location = new LinkedHashMap<>();
        location.put("uri", declaration.file().toUri().toString());
        location.put("range", range);
        return location;
    }
}
