package com.uniyaml.platform;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import com.uniyaml.core.JsonCanonical;
import com.uniyaml.core.ScriptData;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.crafting.RecipeHolder;

/**
 * 真实运行验收：**不合成结论**，只做两件事。
 *
 * <ol>
 *   <li>把游戏自己的日志里"与我们有关/属于错误"的行原样摘出来（{@code last-run.log}）；</li>
 *   <li>把"我们生成的 id 集合"和"游戏内存里真实存在的集合"做差集，
 *       差集里的每一条都是游戏没接受的内容（{@code last-run.json}）。</li>
 * </ol>
 *
 * <p>为什么不用 codec 解析当结论：codec 只校验 JSON 形状。标签是否存在、
 * 原料能不能解析成物品、两条规则是否撞 id、加载器条件是否成立、模组是否在加载期改写——
 * 这些只有真实加载才知道。所以这里的判据是"游戏真的加载到了吗"。</p>
 */
public final class RealRunReport {

    /** 一条"游戏没接受到"的内容。 */
    public record Missing(String kind, String id, String source) {
    }

    public record Report(int expected, List<Missing> missing, List<String> logLines,
                         List<String> logAll, long millis) {

        public boolean ok() {
            return missing.isEmpty();
        }

        public String summary() {
            return "期望 " + expected + " 条，游戏缺少 " + missing.size() + " 条，"
                    + "日志里 " + logLines.size() + " 行可疑（共 " + logAll.size() + " 行）";
        }
    }

    private RealRunReport() {
    }

    public static Report build(MinecraftServer server) {
        long started = System.nanoTime();
        List<Missing> missing = new ArrayList<>();
        int expected = 0;

        Set<String> recipes = new LinkedHashSet<>();
        Set<String> advancements = new LinkedHashSet<>();
        Set<String> lootTables = new LinkedHashSet<>();
        Map<String, String> tagKinds = new LinkedHashMap<>();
        Map<String, String> sources = new LinkedHashMap<>();

        for (Map.Entry<String, ScriptData.Entry> entry : ScriptData.INSTANCE.entries().entrySet()) {
            String path = entry.getKey();
            String source = entry.getValue().source() == null ? "" : entry.getValue().source().toString();
            String id = idFrom(path);
            if (id == null) {
                continue;
            }
            sources.put(id, source);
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
        expected = recipes.size() + advancements.size() + lootTables.size() + tagKinds.size();

        Set<String> actualRecipes = new LinkedHashSet<>();
        for (RecipeHolder<?> holder : server.getRecipeManager().getRecipes()) {
            actualRecipes.add(holder.id().toString());
        }
        for (String id : recipes) {
            if (!actualRecipes.contains(id)) {
                missing.add(new Missing("recipe", id, sources.get(id)));
            }
        }

        Set<String> actualAdvancements = new LinkedHashSet<>();
        server.getAdvancements().getAllAdvancements()
                .forEach(holder -> actualAdvancements.add(holder.id().toString()));
        for (String id : advancements) {
            if (!actualAdvancements.contains(id)) {
                missing.add(new Missing("advancement", id, sources.get(id)));
            }
        }

        // getKeys 是 ReloadableServerRegistries.Holder 的公开 API：战利品表注册表现有 id
        Set<ResourceLocation> actualLootTables = new LinkedHashSet<>(
                server.reloadableRegistries().getKeys(Registries.LOOT_TABLE));
        for (String id : lootTables) {
            ResourceLocation location = com.uniyaml.compat.Ids.tryParse(id);
            boolean present = location != null && actualLootTables.contains(location);
            if (!present) {
                missing.add(new Missing("loot_table", id, sources.get(id)));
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
                missing.add(new Missing("tag", entry.getKey(), sources.get(entry.getKey())));
            }
        }

        List<String> all = readLog(server);
        List<String> suspicious = filterLog(all);
        long millis = (System.nanoTime() - started) / 1_000_000L;
        return new Report(expected, missing, suspicious, all, millis);
    }

    /** {@code data/<ns>/recipe|recipe>/<path>.json} → {@code ns:path}。 */
    private static String idFrom(String path) {
        if (!path.startsWith("data/") || !path.endsWith(".json")) {
            return null;
        }
        String[] parts = path.split("/");
        if (parts.length < 4) {
            return null;
        }
        String namespace = parts[1];
        String rest = path.substring(("data/" + namespace + "/").length());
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
            // tags/<kind>/<path>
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

    /** 读游戏自己的日志（原样，不做解析）。 */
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

    /**
     * 只挑"我们相关 / 明显是错误"的行：不翻译、不改写，原文保留。
     * 这样用户看到的就是游戏说什么，而不是我们转述。
     */
    static List<String> filterLog(List<String> lines) {
        List<String> result = new ArrayList<>();
        for (String line : lines) {
            String lower = line.toLowerCase(Locale.ROOT);
            boolean ours = lower.contains("uniyaml_scripts") || lower.contains("uniyaml:");
            boolean bad = lower.contains("/error")
                    || lower.contains("/warn")
                    || lower.contains("parsing error")
                    || lower.contains("couldn't parse")
                    || lower.contains("failed to")
                    || lower.contains("unknown tag")
                    || lower.contains("validation problem")
                    || lower.contains("not a valid")
                    || lower.contains("duplicate");
            if (ours || bad) {
                result.add(line);
                if (result.size() >= 300) {
                    break;
                }
            }
        }
        return result;
    }

    public static void write(Path configDir, Report report) {
        try {
            Files.createDirectories(configDir);
            Map<String, Object> root = new LinkedHashMap<>();
            root.put("ok", report.ok());
            root.put("expected", report.expected());
            root.put("missing", report.missing().size());
            root.put("millis", report.millis());
            List<Object> missing = new ArrayList<>();
            for (Missing item : report.missing()) {
                Map<String, Object> entry = new LinkedHashMap<>();
                entry.put("kind", item.kind());
                entry.put("id", item.id());
                entry.put("source", item.source());
                missing.add(entry);
            }
            root.put("missingEntries", missing);
            Files.writeString(configDir.resolve("last-run.json"),
                    JsonCanonical.write(root) + "\n", StandardCharsets.UTF_8);
            Files.writeString(configDir.resolve("last-run.log"),
                    String.join("\n", report.logLines()) + "\n", StandardCharsets.UTF_8);
        } catch (Exception e) {
            com.uniyaml.UniYamlCommon.LOGGER.warn("UniYAML: 写出真实运行报告失败", e);
        }
    }
}
