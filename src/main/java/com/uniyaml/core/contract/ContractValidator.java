package com.uniyaml.core.contract;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 契约文件的结构校验（与 {@code schema/uniyaml-contracts-1.schema.json} 同义）。
 *
 * <p>为什么不用现成的 JSON Schema 库：我们需要的报错是com.uniyaml.core.Docs.fmt("路径 + 人话", "path + plain English")，
 * 而且需要额外检查 JSON Schema 表达不了的东西（字段重名、id 格式）。
 * 校验规则以 {@code docs/contracts-spec.md} 为准，这里是它的可执行版本。</p>
 */
public final class ContractValidator {

    private static final Set<String> ROOT_KEYS =
            Set.of("schema", "revision", "minecraft", "loader", "loaderVersion", "modVersions",
                    "tier", "contracts");
    private static final Set<String> CONTRACT_KEYS = Set.of("id", "kind", "mod", "fields");
    private static final Set<String> FIELD_KEYS =
            Set.of("name", "shape", "required", "confidence", "pinned");
    private static final Set<String> LOADERS = Set.of("neoforge", "fabric", "forge");
    private static final Set<String> TIERS = Set.of("auto", "community", "official", "local");
    private static final Set<String> SHAPES = Set.of("string", "number", "boolean", "array", "object");

    private static final Pattern SCHEMA = Pattern.compile("^uniyaml/contracts@[0-9]+$");
    private static final Pattern VERSION = Pattern.compile("^[0-9]+\\.[0-9]+(\\.[0-9]+)?$");
    private static final Pattern ID = com.uniyaml.core.ResourceId.PATTERN;
    private static final Pattern KIND = Pattern.compile("^[a-z_]+$");

    /** 不受信输入的保护：嵌套深度上限。 */
    private static final int MAX_DEPTH = 32;

    private ContractValidator() {
    }

    /** 直接校验 JSON 文本；供第三方工具调用（不需要构造 {@link ContractFile}）。 */
    public static List<String> validateText(String json) {
        return validate(read(json));
    }

    /** 解析 JSON 或 YAML 文本（YAML 是 JSON 的超集，两种输入走同一条路）。 */
    public static Object read(String text) {
        org.yaml.snakeyaml.LoaderOptions options = new org.yaml.snakeyaml.LoaderOptions();
        options.setCodePointLimit(64 * 1024 * 1024);
        org.yaml.snakeyaml.DumperOptions dumper = new org.yaml.snakeyaml.DumperOptions();
        return new org.yaml.snakeyaml.Yaml(
                new org.yaml.snakeyaml.constructor.SafeConstructor(options),
                new org.yaml.snakeyaml.representer.Representer(dumper), dumper, options).load(text);
    }

    public static List<String> validate(Object root) {        List<String> issues = new ArrayList<>();

        if (!(root instanceof Map<?, ?> map)) {
            issues.add(com.uniyaml.core.Docs.fmt("$: 根节点必须是对象", "$: root must be an object"));
            return issues;
        }

        int depth = depthOf(root, 1);
        if (depth > MAX_DEPTH) {
            issues.add(com.uniyaml.core.Docs.fmt("$: 嵌套深度 ", "$: nesting depth ") + depth + com.uniyaml.core.Docs.fmt(" 超过上限 ", " exceeds the limit ") + MAX_DEPTH);
            return issues;
        }

        checkKeys(map, "$", ROOT_KEYS, issues);

        String schema = string(map, "$", "schema", issues);
        if (schema != null && !SCHEMA.matcher(schema).matches()) {
            issues.add(com.uniyaml.core.Docs.fmt("$.schema: 必须形如 uniyaml/contracts@1，实际 `", "$.schema: must look like uniyaml/contracts@1, got `") + schema + "`");
        }

        String minecraft = string(map, "$", "minecraft", issues);
        if (minecraft != null && !VERSION.matcher(minecraft).matches()) {
            issues.add(com.uniyaml.core.Docs.fmt("$.minecraft: 必须是精确版本号（如 1.21.1），实际 `", "$.minecraft: must be an exact version (e.g. 1.21.1), got `") + minecraft + "`");
        }

        String loader = string(map, "$", "loader", issues);
        if (loader != null && !LOADERS.contains(loader)) {
            issues.add(com.uniyaml.core.Docs.fmt("$.loader: 未知加载器 `", "$.loader: unknown loader `") + loader + "`，可选 " + String.join(", ", LOADERS));
        }

        if (map.get("loaderVersion") != null) {
            string(map, "$", "loaderVersion", issues);
        }

        if (map.get("tier") != null) {
            String tier = string(map, "$", "tier", issues);
            if (tier != null && !TIERS.contains(tier.toLowerCase(Locale.ROOT))) {
                issues.add(com.uniyaml.core.Docs.fmt("$.tier: 未知等级 `", "$.tier: unknown tier `") + tier + "`，可选 " + String.join(", ", TIERS));
            }
        }

        if (map.get("modVersions") != null) {
            if (map.get("modVersions") instanceof Map<?, ?> mods) {
                mods.forEach((mod, version) -> {
                    if (!(version instanceof String)) {
                        issues.add("$.modVersions." + mod + com.uniyaml.core.Docs.fmt(": 版本必须是字符串", ": the version must be a string"));
                    }
                });
            } else {
                issues.add(com.uniyaml.core.Docs.fmt("$.modVersions: 必须是对象（mod → 版本）", "$.modVersions: must be an object (mod -> version)"));
            }
        }

        if (map.get("contracts") instanceof List<?> contracts) {
            Set<String> seenIds = new HashSet<>();
            for (int i = 0; i < contracts.size(); i++) {
                validateContract(contracts.get(i), "$.contracts[" + i + "]", seenIds, issues);
            }
        } else {
            issues.add(com.uniyaml.core.Docs.fmt("$.contracts: 必须是数组", "$.contracts: must be an array"));
        }

        return issues;
    }

    private static void validateContract(Object value, String path, Set<String> seenIds, List<String> issues) {
        if (!(value instanceof Map<?, ?> map)) {
            issues.add(path + com.uniyaml.core.Docs.fmt(": 必须是对象", ": must be an object"));
            return;
        }

        checkKeys(map, path, CONTRACT_KEYS, issues);

        String id = string(map, path, "id", issues);
        if (id != null) {
            if (!ID.matcher(id).matches()) {
                issues.add(path + com.uniyaml.core.Docs.fmt(".id: id 必须形如 namespace:path，实际 `", ".id: the id must look like namespace:path, got `") + id + "`");
            }
            if (!seenIds.add(id)) {
                issues.add(path + com.uniyaml.core.Docs.fmt(".id: 同一文件中 id 重复 `", ".id: duplicate id in the same file `") + id + "`");
            }
        }

        if (map.get("kind") != null) {
            String kind = string(map, path, "kind", issues);
            if (kind != null && !KIND.matcher(kind).matches()) {
                issues.add(path + com.uniyaml.core.Docs.fmt(".kind: kind 只能包含小写字母和下划线，实际 `", ".kind: kind may only contain lower-case letters and underscores, got `") + kind + "`");
            }
        }

        if (map.get("mod") != null) {
            string(map, path, "mod", issues);
        }

        if (!(map.get("fields") instanceof List<?> fields)) {
            issues.add(path + com.uniyaml.core.Docs.fmt(".fields: 必须是数组", ".fields: must be an array"));
            return;
        }

        Set<String> seenNames = new HashSet<>();
        for (int i = 0; i < fields.size(); i++) {
            validateField(fields.get(i), path + ".fields[" + i + "]", seenNames, issues);
        }
    }

    private static void validateField(Object value, String path, Set<String> seenNames, List<String> issues) {
        if (!(value instanceof Map<?, ?> map)) {
            issues.add(path + com.uniyaml.core.Docs.fmt(": 必须是对象", ": must be an object"));
            return;
        }

        checkKeys(map, path, FIELD_KEYS, issues);

        String name = string(map, path, "name", issues);
        if (name != null && !seenNames.add(name)) {
            issues.add(path + com.uniyaml.core.Docs.fmt(".name: 同一契约内字段名重复 `", ".name: duplicate field name in the same contract `") + name + "`");
        }

        String shape = string(map, path, "shape", issues);
        if (shape != null && !SHAPES.contains(shape)) {
            issues.add(path + com.uniyaml.core.Docs.fmt(".shape: 未知形状 `", ".shape: unknown shape `") + shape + "`，可选 " + String.join(", ", SHAPES));
        }

        if (map.get("required") != null && !(map.get("required") instanceof Boolean)) {
            issues.add(path + com.uniyaml.core.Docs.fmt(".required: 必须是布尔值", ".required: must be a boolean"));
        }
        if (map.get("pinned") != null && !(map.get("pinned") instanceof Boolean)) {
            issues.add(path + com.uniyaml.core.Docs.fmt(".pinned: 必须是布尔值", ".pinned: must be a boolean"));
        }
        if (map.get("confidence") != null) {
            if (map.get("confidence") instanceof Number number) {
                double confidence = number.doubleValue();
                if (confidence < 0 || confidence > 1) {
                    issues.add(path + com.uniyaml.core.Docs.fmt(".confidence: 必须在 0~1 之间，实际 ", ".confidence: must be within 0..1, got ") + confidence);
                }
            } else {
                issues.add(path + com.uniyaml.core.Docs.fmt(".confidence: 必须是数字", ".confidence: must be a number"));
            }
        }
    }

    private static void checkKeys(Map<?, ?> map, String path, Set<String> allowed, List<String> issues) {
        for (Object key : map.keySet()) {
            String name = String.valueOf(key);
            if (allowed.contains(name) || name.startsWith("x-")) {
                continue;
            }
            issues.add(path + "." + name + com.uniyaml.core.Docs.fmt(": 未知键；标准之外的键必须以 `x-` 前缀命名", ": unknown key; keys outside the standard must be prefixed with `x-`"));
        }
    }

    private static String string(Map<?, ?> map, String path, String key, List<String> issues) {
        Object value = map.get(key);
        if (value == null) {
            issues.add(path + "." + key + com.uniyaml.core.Docs.fmt(": 缺少必填字段", ": missing a required field"));
            return null;
        }
        if (!(value instanceof String text)) {
            issues.add(path + "." + key + ": 必须是字符串（YAML 里请加引号，例如 \"1.21.1\"）；"
                    + "实际是" + value.getClass().getSimpleName() + " `" + value + "`");
            return null;
        }
        return text;
    }

    /** 计算嵌套深度，用于拒绝病态输入。 */
    private static int depthOf(Object value, int current) {
        if (value instanceof Map<?, ?> map) {
            int max = current;
            for (Object child : map.values()) {
                max = Math.max(max, depthOf(child, current + 1));
            }
            return max;
        }
        if (value instanceof List<?> list) {
            int max = current;
            for (Object child : list) {
                max = Math.max(max, depthOf(child, current + 1));
            }
            return max;
        }
        return current;
    }
}
