package com.uniyaml.probe;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import com.mojang.logging.LogUtils;
import com.uniyaml.core.JsonCanonical;
import com.uniyaml.core.contract.ContractValidator;
import com.uniyaml.core.contract.Oracle;
import com.uniyaml.core.contract.ProbedContract;
import com.uniyaml.core.contract.RecipeProbe;
import com.uniyaml.platform.Platforms;
import net.minecraft.SharedConstants;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;

/**
 * 批量契约生成：读 {@code config/uniyaml/probe.txt}，逐类型探测并写出契约文件。
 *
 * <p>候选字段名与取值来自<b>真实配方 JSON</b>（所有数据包，包括其他模组的），
 * 所以枚举字段也能猜中；必填/可选仍由 codec 实测决定。</p>
 *
 * <p>文件：{@code probe.txt} 每行一个配方类型 id，或写 {@code auto} 自动发现。</p>
 */
public final class ContractProbeRunner {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static volatile boolean ready;
    private static volatile boolean applied;

    private ContractProbeRunner() {
    }

    /** 探针尚未完成时，脚本初次加载不应把旧契约当成结论。 */
    public static boolean isPending(java.nio.file.Path configDir) {
        return Files.isRegularFile(configDir.resolve("uniyaml").resolve("probe.txt")) && !ready;
    }

    public static boolean isApplied() {
        return applied;
    }

    public static void markApplied() {
        applied = true;
    }

    public static boolean runIfConfigured(MinecraftServer server) {
        try {
            return runProbe(server);
        } finally {
            ready = true;
            com.uniyaml.core.contract.ContractLibrary.INSTANCE.setLenient(false);
        }
    }

    private static boolean runProbe(MinecraftServer server) {
        Path config = Platforms.get().configDir().resolve("uniyaml");
        Path probeFile = config.resolve("probe.txt");
        if (!Files.isRegularFile(probeFile)) {
            return false;
        }

        List<String> lines;
        try {
            lines = Files.readAllLines(probeFile, StandardCharsets.UTF_8).stream()
                    .map(String::trim)
                    .filter(line -> !line.isEmpty() && !line.startsWith("#"))
                    .toList();
        } catch (Exception e) {
            LOGGER.error("UniYAML: 读取 probe.txt 失败", e);
            return false;
        }

        Oracle oracle = Platforms.get().recipeOracle(server.registryAccess());
        if (oracle == null) {
            LOGGER.warn("UniYAML: 当前加载器不提供配方探测，跳过契约生成");
            return false;
        }

        Scan scan = scanObservedCandidates(server);
        Map<String, Map<String, List<Object>>> observed = scan.values();
        boolean auto = lines.stream().anyMatch(line -> line.equalsIgnoreCase("auto"));
        Set<String> types = auto ? new TreeSet<>(observed.keySet()) : new TreeSet<>(lines);
        if (types.isEmpty()) {
            LOGGER.warn("UniYAML: 没有可探测的配方类型（probe.txt 为空且没有扫描到数据）");
            return false;
        }

        RecipeProbe probe = new RecipeProbe(oracle);
        Path outDir = config.resolve("contracts");
        int totalFields = 0;
        int requiredFields = 0;
        int completeTypes = 0;

        for (String type : types) {
            ProbedContract contract = probe.probe(type, observed.getOrDefault(type, Map.of()));
            write(outDir, contract, type,
                    scan.elementKeys().getOrDefault(type, Map.of()),
                    observed.getOrDefault(type, Map.of()).keySet());
            totalFields += contract.fields().size();
            requiredFields += contract.requiredNames().size();
            if (contract.fields().stream().anyMatch(ProbedContract.Field::required)
                    && contract.notes().isEmpty()) {
                completeTypes++;
            }
            LOGGER.info("UniYAML: 探测 {} → {} 个字段（必填 {}），备注 {}",
                    type, contract.fields().size(), contract.requiredNames().size(),
                    contract.notes());
        }

        LOGGER.info("UniYAML: 契约生成完成：{} 个类型（完整 {}），{} 个字段（必填 {}），输出 {}",
                types.size(), completeTypes, totalFields, requiredFields, outDir);
        return true;
    }

    private record Scan(Map<String, Map<String, List<Object>>> values,
                        Map<String, Map<String, Set<String>>> elementKeys) {
    }

    /** 扫描所有配方 JSON：类型 -> 字段 -> 观察到的取值（含数组元素的键集合）。 */
    private static Scan scanObservedCandidates(MinecraftServer server) {
        Map<String, Map<String, List<Object>>> result = new TreeMap<>();
        Map<String, Map<String, Set<String>>> elementKeys = new TreeMap<>();

        Map<ResourceLocation, Resource> resources;
        try {
            resources = server.getResourceManager()
                    .listResources("recipe", location -> location.getPath().endsWith(".json"));
        } catch (Exception e) {
            LOGGER.error("UniYAML: 扫描配方资源失败", e);
            return new Scan(new TreeMap<>(), new TreeMap<>());
        }

        resources.forEach((location, resource) -> {
            // 跳过本模组自己的命名空间：坏示例会污染契约的元素键集合
            if (location.getNamespace().equals("uniyaml")) {
                return;
            }
            try (var stream = resource.open()) {
                String text = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
                Object parsed = ContractValidator.read(text);
                if (!(parsed instanceof Map<?, ?> map) || !(map.get("type") instanceof String type)) {
                    return;
                }
                Map<String, List<Object>> fields =
                        result.computeIfAbsent(type, key -> new TreeMap<>());
                map.forEach((key, value) -> {
                    if (value == null) {
                        return;
                    }
                    if (value instanceof List<?> elements) {
                        for (Object element : elements) {
                            if (element instanceof Map<?, ?> object) {
                                Set<String> keys = elementKeys
                                        .computeIfAbsent(type, ignored2 -> new TreeMap<>())
                                        .computeIfAbsent(String.valueOf(key),
                                                ignored2 -> new TreeSet<>());
                                object.keySet().forEach(k -> keys.add(String.valueOf(k)));
                            }
                        }
                    }
                    List<Object> values = fields.computeIfAbsent(String.valueOf(key),
                            ignored -> new ArrayList<>());
                    for (Object candidate : flatten(value)) {
                        if (values.size() >= 8) {
                            break;
                        }
                        if (!values.contains(candidate)) {
                            values.add(candidate);
                        }
                    }
                });
            } catch (Exception ignored) {
                // 单个坏文件不影响整体扫描
            }
        });

        return new Scan(result, elementKeys);
    }

    /** 复杂值（地图列表）整体和内部元素都作为候选。 */
    private static List<Object> flatten(Object value) {
        List<Object> values = new ArrayList<>();
        values.add(value);
        if (value instanceof List<?> list) {
            values.addAll(list);
        }
        return values;
    }

    private static void write(Path dir, ProbedContract contract, String type,
                              Map<String, Set<String>> elementKeys,
                              Set<String> observedNames) {
        String namespace = type.contains(":") ? type.substring(0, type.indexOf(':')) : "minecraft";
        String path = type.contains(":") ? type.substring(type.indexOf(':') + 1) : type;

        List<Object> fields = new ArrayList<>();
        for (ProbedContract.Field field : contract.fields()) {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("name", field.name());
            map.put("shape", field.shape().name().toLowerCase(java.util.Locale.ROOT));
            map.put("required", field.required());
            map.put("confidence", field.required() ? 1.0 : 0.8);
            Set<String> keys = elementKeys.get(field.name());
            if (keys != null && !keys.isEmpty()) {
                map.put("x-element-keys", new ArrayList<>(keys));
            }
            fields.add(map);
        }

        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("id", type);
        entry.put("kind", "recipe_type");
        entry.put("mod", namespace);
        entry.put("fields", fields);
        entry.put("x-observed-fields", new TreeSet<>(observedNames));
        if (!contract.notes().isEmpty()) {
            entry.put("x-notes", contract.notes());
        }
        if (!contract.example().isEmpty()) {
            entry.put("x-example", contract.example());
            entry.put("x-verified", true);
        } else {
            entry.put("x-verified", false);
        }

        Map<String, Object> root = new LinkedHashMap<>();
        root.put("schema", "uniyaml/contracts@1");
        root.put("minecraft", SharedConstants.getCurrentVersion().getName());
        root.put("loader", Platforms.get().loaderId());
        root.put("tier", "auto");
        root.put("contracts", List.of(entry));

        try {
            Files.createDirectories(dir);
            Path target = dir.resolve("auto-" + namespace + "-" + path.replace('/', '-') + ".json");
            Files.writeString(target, JsonCanonical.write(root) + "\n", StandardCharsets.UTF_8);
        } catch (Exception e) {
            LOGGER.error("UniYAML: 写出契约失败 {}", type, e);
        }
    }
}
