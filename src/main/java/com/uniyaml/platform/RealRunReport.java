package com.uniyaml.platform;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.uniyaml.core.JsonCanonical;
import com.uniyaml.core.ScriptData;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.crafting.RecipeHolder;

/**
 * 预编译：把游戏的真实结论映射回工作区源码，报错格式与编辑器一致。
 *
 * <p>只报"能指到我们生成内容"的结论：游戏日志里其它模组的 INFO/WARN 不进入结论，
 * 用户要看完整日志就自己开 {@code logs/latest.log}，我们不干预。</p>
 *
 * <p>判据两条：差集（我们生成了、游戏没有）+ 指向我们内容的 WARN/ERROR 日志行，
 * 两条都映射回 YAML 的文件:行:列。</p>
 */
public final class RealRunReport {

    /** 映射到的源码位置。 */
    public record Origin(Path file, int line, int column) {

        public String label() {
            if (file == null) {
                return "";
            }
            String name = file.getFileName() == null ? file.toString() : file.getFileName().toString();
            return name + ":" + line + ":" + column;
        }
    }

    public record Problem(String kind, String id, Origin origin, String message) {
    }

    public record LogHit(String id, Origin origin, String line) {
    }

    public record Report(int expected, List<Problem> problems, List<LogHit> logHits,
                         int scannedLines, long millis) {

        public boolean ok() {
            return problems.isEmpty() && logHits.isEmpty();
        }

        public String summary() {
            return "期望 " + expected + " 条；游戏未接受 " + problems.size()
                    + " 条；指向我们内容的日志 " + logHits.size()
                    + " 行（共扫描 " + scannedLines + " 行）";
        }

        /** 与 lint 同一套格式：code + 文件:行:列 + 游戏原话。 */
        public String render() {
            StringBuilder text = new StringBuilder();
            for (Problem problem : problems) {
                text.append("error[UY120]: 游戏没有加载 ").append(problem.kind())
                        .append(" `").append(problem.id()).append('`');
                if (!problem.message().isEmpty()) {
                    text.append("  = 游戏原话: ").append(problem.message());
                }
                if (problem.origin() != null && problem.origin().file() != null) {
                    text.append("  --> ").append(problem.origin().label());
                }
                text.append('\n');
            }
            for (LogHit hit : logHits) {
                text.append("error[UY121]: 游戏报告了我们的内容 `").append(hit.id()).append('`');
                if (hit.origin() != null && hit.origin().file() != null) {
                    text.append("  --> ").append(hit.origin().label());
                }
                text.append("  = 游戏原话: ").append(stripTimestamp(hit.line())).append('\n');
            }
            return text.toString();
        }
    }

    private static final Pattern ID_TOKEN = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");

    private RealRunReport() {
    }

    public static Report build(MinecraftServer server) {
        long started = System.nanoTime();

        Map<String, String> idByPath = new LinkedHashMap<>();
        Map<String, Path> sourceByPath = new LinkedHashMap<>();
        for (Map.Entry<String, ScriptData.Entry> entry : ScriptData.INSTANCE.entries().entrySet()) {
            String id = idFrom(entry.getKey());
            if (id != null) {
                idByPath.put(entry.getKey(), id);
                sourceByPath.put(entry.getKey(), entry.getValue().source());
            }
        }

        List<Problem> problems = new ArrayList<>();
        Set<String> recipes = new LinkedHashSet<>();
        Set<String> advancements = new LinkedHashSet<>();
        Set<String> lootTables = new LinkedHashSet<>();
        Map<String, String> tagKinds = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : idByPath.entrySet()) {
            String path = entry.getKey();
            String id = entry.getValue();
            if (isDir(path, "recipe")) {
                recipes.add(id);
            } else if (isDir(path, "advancement")) {
                advancements.add(id);
            } else if (isDir(path, "loot_table")) {
                lootTables.add(id);
            } else if (path.contains("/tags/")) {
                tagKinds.put(id, path.contains("/tags/item") || path.contains("/tags/items")
                        ? "item" : "block");
            }
        }
        int expected = recipes.size() + advancements.size() + lootTables.size() + tagKinds.size();

        Set<String> actualRecipes = new LinkedHashSet<>();
        for (RecipeHolder<?> holder : server.getRecipeManager().getRecipes()) {
            actualRecipes.add(holder.id().toString());
        }
        for (String id : recipes) {
            if (!actualRecipes.contains(id)) {
                problems.add(new Problem("recipe", id, locate(id, idByPath, sourceByPath), ""));
            }
        }

        Set<String> actualAdvancements = new LinkedHashSet<>();
        server.getAdvancements().getAllAdvancements()
                .forEach(holder -> actualAdvancements.add(holder.id().toString()));
        for (String id : advancements) {
            if (!actualAdvancements.contains(id)) {
                problems.add(new Problem("advancement", id,
                        locate(id, idByPath, sourceByPath), ""));
            }
        }

        Set<ResourceLocation> actualLoot = new LinkedHashSet<>(
                server.reloadableRegistries().getKeys(Registries.LOOT_TABLE));
        for (String id : lootTables) {
            ResourceLocation location = com.uniyaml.compat.Ids.tryParse(id);
            if (location == null || !actualLoot.contains(location)) {
                problems.add(new Problem("loot_table", id,
                        locate(id, idByPath, sourceByPath), ""));
            }
        }

        for (Map.Entry<String, String> entry : tagKinds.entrySet()) {
            ResourceLocation location = com.uniyaml.compat.Ids.tryParse(entry.getKey());
            if (location == null) {
                continue;
            }
            boolean present = entry.getValue().equals("item")
                    ? net.minecraft.core.registries.BuiltInRegistries.ITEM.getTagNames()
                    .anyMatch(tag -> tag.location().equals(location))
                    : net.minecraft.core.registries.BuiltInRegistries.BLOCK.getTagNames()
                    .anyMatch(tag -> tag.location().equals(location));
            if (!present) {
                problems.add(new Problem("tag", entry.getKey(),
                        locate(entry.getKey(), idByPath, sourceByPath), ""));
            }
        }

        // 日志：只留指向我们内容、且是 WARN/ERROR 的游戏行，按 id+内容去重
        List<String> lines = readLog(server);
        List<LogHit> hits = new ArrayList<>();
        Map<String, Origin> originCache = new LinkedHashMap<>();
        Set<String> seen = new LinkedHashSet<>();
        for (String line : lines) {
            Matcher matcher = ID_TOKEN.matcher(line);
            String matched = null;
            while (matcher.find()) {
                if (idByPath.containsValue(matcher.group())) {
                    matched = matcher.group();
                    break;
                }
            }
            boolean packMention = line.contains("uniyaml_scripts");
            if (matched == null && !packMention) {
                continue;
            }
            // 只看游戏侧 WARN/ERROR：我们自己的日志、源码片段、INFO 都不算
            if (line.contains("com.uniyaml.") || line.contains("co.un.")) {
                continue;
            }
            if (!line.contains("[WARN]") && !line.contains("[ERROR]")) {
                continue;
            }
            String key = (matched == null ? "uniyaml_scripts" : matched)
                    + "|" + stripTimestamp(line);
            if (!seen.add(key)) {
                continue;
            }
            Origin origin = matched == null
                    ? locate("uniyaml_scripts", idByPath, sourceByPath)
                    : originCache.computeIfAbsent(matched,
                            id -> locate(id, idByPath, sourceByPath));
            hits.add(new LogHit(matched == null ? "uniyaml_scripts" : matched, origin, line));
            if (hits.size() >= 200) {
                break;
            }
        }

        // 把游戏原话挂到"没加载"的问题上
        for (int i = 0; i < problems.size(); i++) {
            Problem problem = problems.get(i);
            for (LogHit hit : hits) {
                if (problem.id().equals(hit.id())) {
                    problems.set(i, new Problem(problem.kind(), problem.id(),
                            problem.origin(), stripTimestamp(hit.line())));
                    break;
                }
            }
        }

        long millis = (System.nanoTime() - started) / 1_000_000L;
        return new Report(expected, problems, hits, lines.size(), millis);
    }

    private static Origin locate(String id, Map<String, String> idByPath,
                                 Map<String, Path> sourceByPath) {
        List<String> candidates = new ArrayList<>();
        candidates.add(id);
        int colon = id.indexOf(':');
        if (colon > 0) {
            candidates.add(id.substring(colon + 1));
        }
        for (Map.Entry<String, String> entry : idByPath.entrySet()) {
            if (!entry.getValue().equals(id)) {
                continue;
            }
            Path source = sourceByPath.get(entry.getKey());
            if (source == null) {
                return locateInScripts(candidates);
            }
            try {
                List<String> lines = Files.readAllLines(source, StandardCharsets.UTF_8);
                for (String candidate : candidates) {
                    for (int i = 0; i < lines.size(); i++) {
                        int index = lines.get(i).indexOf(candidate);
                        if (index >= 0) {
                            return new Origin(source, i + 1, index + 1);
                        }
                    }
                }
            } catch (IOException ignored) {
                // 读不到就退回文件首行
            }
            return new Origin(source, 1, 1);
        }
        return locateInScripts(candidates);
    }

    /** 源文件未知（例如聚合产物）时，在脚本根目录里按 id 搜索。 */
    private static Origin locateInScripts(List<String> candidates) {
        Path root;
        try {
            root = Platforms.get().configDir().resolve("uniyaml/scripts");
        } catch (Exception e) {
            return null;
        }
        if (!Files.isDirectory(root)) {
            return null;
        }
        try (var stream = Files.walk(root)) {
            for (Path file : stream.filter(Files::isRegularFile)
                    .filter(path -> path.toString().endsWith(".yaml")
                            || path.toString().endsWith(".yml"))
                    .sorted().toList()) {
                List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
                for (String candidate : candidates) {
                    for (int i = 0; i < lines.size(); i++) {
                        int index = lines.get(i).indexOf(candidate);
                        if (index >= 0) {
                            return new Origin(file, i + 1, index + 1);
                        }
                    }
                }
            }
        } catch (IOException ignored) {
            return null;
        }
        return null;
    }

    private static String stripTimestamp(String line) {
        String text = line;
        int first = text.indexOf(']');
        if (text.startsWith("[") && first > 0) {
            text = text.substring(first + 1).trim();
            int second = text.indexOf(']');
            if (text.startsWith("[") && second > 0) {
                text = text.substring(second + 1).trim();
            }
        }
        return text;
    }

    private static String idFrom(String path) {
        if (!path.startsWith("data/") || !path.endsWith(".json")) {
            return null;
        }
        int nsEnd = path.indexOf('/', "data/".length());
        if (nsEnd < 0) {
            return null;
        }
        String namespace = path.substring("data/".length(), nsEnd);
        String rest = path.substring(nsEnd + 1);
        int slash = rest.indexOf('/');
        if (slash <= 0) {
            return null;
        }
        String dir = rest.substring(0, slash);
        if (!dir.equals("recipe") && !dir.equals("recipes")
                && !dir.equals("advancement") && !dir.equals("advancements")
                && !dir.equals("loot_table") && !dir.equals("loot_tables")
                && !dir.equals("tags")) {
            return null;
        }
        String tail = rest.substring(slash + 1);
        if (dir.equals("tags")) {
            int kindSlash = tail.indexOf('/');
            if (kindSlash <= 0) {
                return null;
            }
            tail = tail.substring(kindSlash + 1);
        }
        if (tail.endsWith(".json")) {
            tail = tail.substring(0, tail.length() - 5);
        }
        return namespace + ":" + tail;
    }

    private static boolean isDir(String path, String dir) {
        return path.contains("/" + dir + "/") || path.contains("/" + dir + "s/");
    }

    private static List<String> readLog(MinecraftServer server) {
        List<String> lines = new ArrayList<>();
        Path log = logFile(server);
        if (log == null || !Files.isRegularFile(log)) {
            return lines;
        }
        try {
            lines.addAll(Files.readAllLines(log, StandardCharsets.UTF_8));
        } catch (IOException ignored) {
            // 读不到日志就只靠差集
        }
        return lines;
    }

    static Path logFile(MinecraftServer server) {
        try {
            Path config = Platforms.get().configDir();
            Path gameDir = config.getParent();
            return gameDir == null ? null : gameDir.resolve("logs").resolve("latest.log");
        } catch (Exception e) {
            return null;
        }
    }

    public static void write(Path configDir, Report report) {
        try {
            Files.createDirectories(configDir);
            Map<String, Object> root = new LinkedHashMap<>();
            root.put("ok", report.ok());
            root.put("expected", report.expected());
            root.put("problems", report.problems().size());
            root.put("logHits", report.logHits().size());
            root.put("scannedLines", report.scannedLines());
            root.put("millis", report.millis());
            List<Object> entries = new ArrayList<>();
            for (Problem problem : report.problems()) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("kind", problem.kind());
                item.put("id", problem.id());
                item.put("file", problem.origin() == null || problem.origin().file() == null
                        ? "" : problem.origin().file().toString());
                item.put("line", problem.origin() == null ? 0 : problem.origin().line());
                item.put("message", problem.message());
                entries.add(item);
            }
            root.put("entries", entries);
            Files.writeString(configDir.resolve("last-run.json"),
                    JsonCanonical.write(root) + "\n", StandardCharsets.UTF_8);
            Files.writeString(configDir.resolve("last-run.diag"),
                    report.render(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            com.uniyaml.UniYamlCommon.LOGGER.warn("UniYAML: 写出预编译报告失败", e);
        }
    }
}
