package com.uniyaml.core.pack;

import java.util.LinkedHashMap;
import java.util.Map;

import com.uniyaml.core.JsonWriter;

/**
 * {@code pack.mcmeta} 的生成。
 *
 * <p>版本号取自 1.21.1 的 {@code version.json}：resource 34、data 48。
 * 一个包同时供数据包和资源包使用，所以用 {@code supported_formats} 覆盖 [34, 48]，
 * 否则 Minecraft 会把其中一种判成"版本不兼容"。</p>
 */
public final class PackMeta {

    public static final int RESOURCE_FORMAT = 34;
    public static final int DATA_FORMAT = 48;
    public static final int MIN_FORMAT = RESOURCE_FORMAT;
    public static final int MAX_FORMAT = DATA_FORMAT;

    private PackMeta() {
    }

    public static Map<String, Object> sections(String description, int packFormat) {
        Map<String, Object> supported = new LinkedHashMap<>();
        supported.put("min_inclusive", MIN_FORMAT);
        supported.put("max_inclusive", MAX_FORMAT);

        Map<String, Object> pack = new LinkedHashMap<>();
        pack.put("description", description);
        pack.put("pack_format", packFormat);
        pack.put("supported_formats", supported);

        Map<String, Object> root = new LinkedHashMap<>();
        root.put("pack", pack);
        return root;
    }

    public static String json(String description) {
        return JsonWriter.write(sections(description, DATA_FORMAT));
    }

    /** 资源包视角的 pack.mcmeta（pack_format 用 34）。 */
    public static String resourceJson(String description) {
        return JsonWriter.write(sections(description, RESOURCE_FORMAT));
    }
}
