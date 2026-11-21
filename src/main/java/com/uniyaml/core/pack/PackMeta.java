package com.uniyaml.core.pack;

import java.util.LinkedHashMap;
import java.util.Map;

import com.uniyaml.core.JsonWriter;
import com.uniyaml.core.McVersion;

/**
 * {@code pack.mcmeta} 的生成。
 *
 * <p>格式号随目标版本走：1.21.1 数据 48 / 资源 34；1.20.1 两者都是 15。
 * 1.21.1 一个包同时供数据包和资源包使用，所以用 {@code supported_formats} 覆盖 [34, 48]，
 * 否则 Minecraft 会把其中一种判成"版本不兼容"；1.20.1 没有这个键，写的是纯 {@code pack_format}。</p>
 */
public final class PackMeta {

    public static final int RESOURCE_FORMAT = 34;
    public static final int DATA_FORMAT = 48;
    public static final int MIN_FORMAT = RESOURCE_FORMAT;
    public static final int MAX_FORMAT = DATA_FORMAT;

    private PackMeta() {
    }

    public static Map<String, Object> sections(String description, int packFormat) {
        McVersion version = McVersion.current();
        Map<String, Object> pack = new LinkedHashMap<>();
        pack.put("description", description);
        pack.put("pack_format", packFormat);
        // supported_formats 是 1.20.2 才加的键；1.20.1 写了会被忽略，但干净的包不该有它
        if (version.supportsSupportedFormats()) {
            Map<String, Object> supported = new LinkedHashMap<>();
            supported.put("min_inclusive", version.resourcePackFormat());
            supported.put("max_inclusive", version.dataPackFormat());
            pack.put("supported_formats", supported);
        }

        Map<String, Object> root = new LinkedHashMap<>();
        root.put("pack", pack);
        return root;
    }

    public static String json(String description) {
        return JsonWriter.write(sections(description, McVersion.current().dataPackFormat()));
    }

    /** 资源包视角的 pack.mcmeta（pack_format 用 34）。 */
    public static String resourceJson(String description) {
        return JsonWriter.write(sections(description, RESOURCE_FORMAT));
    }
}
