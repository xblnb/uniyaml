package com.uniyaml.core.contract;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/**
 * 一份可分享的契约文件（JSON）。
 *
 * <p>文件自带版本绑定：Minecraft 版本、加载器、加载器版本、以及各 mod 的版本。
 * 版本对不上的文件整体拒绝——这是com.uniyaml.core.Docs.fmt("数据化契约", "datapack contract")能安全共享的前提。</p>
 *
 * <pre>
 * {
 *   "schema": "uniyaml/contracts@1",
 *   "minecraft": "1.21.1",
 *   "loader": "neoforge",
 *   "loaderVersion": "21.1.251",
 *   "modVersions": { "create": "6.0.4" },
 *   "tier": "community",
 *   "contracts": [
 *     { "id": "create:crushing", "kind": "recipe_type",
 *       "fields": [ { "name": "ingredients", "shape": "array", "required": true, "confidence": 1.0 } ] }
 *   ]
 * }
 * </pre>
 */
public record ContractFile(String schema, String minecraft, String loader, String loaderVersion,
                           Map<String, String> modVersions, TrustTier tier, String origin,
                           List<ContractEntry> entries) {

    public static final String SCHEMA_PREFIX = "uniyaml/contracts@";

    public ContractFile {
        modVersions = Map.copyOf(modVersions);
        entries = List.copyOf(entries);
    }

    public static ContractFile parse(String json, String origin) {
        Object root = new Yaml(new SafeConstructor(new LoaderOptions())).load(json);
        if (!(root instanceof Map<?, ?> map)) {
            throw new IllegalArgumentException(origin + com.uniyaml.core.Docs.fmt(": 契约文件根节点必须是对象", ": contract root must be an object"));
        }

        List<String> issues = ContractValidator.validate(root);
        if (!issues.isEmpty()) {
            int shown = Math.min(8, issues.size());
            StringBuilder message = new StringBuilder(origin).append(com.uniyaml.core.Docs.fmt(": 契约文件不合规（", ": contract is not valid ("))
                    .append(issues.size()).append(com.uniyaml.core.Docs.fmt(" 项）", " issue(s))"));
            issues.subList(0, shown).forEach(issue -> message.append("\n  - ").append(issue));
            if (issues.size() > shown) {
                message.append("\n  - …");
            }
            throw new IllegalArgumentException(message.toString());
        }

        String schema = string(map, "schema", "");
        if (!schema.startsWith(SCHEMA_PREFIX)) {
            throw new IllegalArgumentException(origin + com.uniyaml.core.Docs.fmt(": 不支持的 schema `", ": unsupported schema `") + schema + "`，期望 "
                    + SCHEMA_PREFIX + "N");
        }

        String minecraft = string(map, "minecraft", "");
        String loader = string(map, "loader", "");
        if (minecraft.isEmpty() || loader.isEmpty()) {
            throw new IllegalArgumentException(origin + com.uniyaml.core.Docs.fmt(": 缺少 minecraft 或 loader 版本绑定", ": missing the minecraft or loader version binding"));
        }

        TrustTier tier = TrustTier.AUTO;
        String tierText = string(map, "tier", "auto");
        try {
            tier = TrustTier.valueOf(tierText.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(origin + com.uniyaml.core.Docs.fmt(": 未知的 tier `", ": unknown tier `") + tierText + "`");
        }

        Map<String, String> modVersions = new LinkedHashMap<>();
        if (map.get("modVersions") instanceof Map<?, ?> mods) {
            mods.forEach((key, value) -> modVersions.put(String.valueOf(key), String.valueOf(value)));
        }

        List<ContractEntry> entries = new ArrayList<>();
        if (map.get("contracts") instanceof List<?> contracts) {
            for (Object item : contracts) {
                if (item instanceof Map<?, ?> entry) {
                    entries.add(parseEntry(entry, origin));
                }
            }
        }

        return new ContractFile(schema, minecraft, loader,
                string(map, "loaderVersion", ""), modVersions, tier, origin, entries);
    }

    private static ContractEntry parseEntry(Map<?, ?> map, String origin) {
        String id = string(map, "id", "");
        if (id.isEmpty()) {
            throw new IllegalArgumentException(origin + com.uniyaml.core.Docs.fmt(": 契约条目缺少 id", ": contract entry has no id"));
        }
        String kind = string(map, "kind", "recipe_type");
        String mod = string(map, "mod", "");

        List<ContractField> fields = new ArrayList<>();
        if (map.get("fields") instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> field) {
                    String name = string(field, "name", "");
                    if (name.isEmpty()) {
                        continue;
                    }
                    fields.add(new ContractField(name,
                            shapeOf(string(field, "shape", "string"), origin),
                            Boolean.TRUE.equals(field.get("required")),
                            number(field.get("confidence"), 0.5),
                            Boolean.TRUE.equals(field.get("pinned"))));
                }
            }
        }
        return new ContractEntry(id, kind, mod, fields);
    }

    private static JsonShape shapeOf(String text, String origin) {
        try {
            return JsonShape.valueOf(text.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(origin + com.uniyaml.core.Docs.fmt(": 未知的字段形状 `", ": unknown field shape `") + text + "`");
        }
    }

    private static String string(Map<?, ?> map, String key, String fallback) {
        Object value = map.get(key);
        return value == null ? fallback : String.valueOf(value);
    }

    private static double number(Object value, double fallback) {
        return value instanceof Number number ? number.doubleValue() : fallback;
    }
}
