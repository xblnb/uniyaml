package com.uniyaml.core.pack;

import java.util.LinkedHashMap;
import java.util.Map;

import com.uniyaml.core.JsonWriter;
import com.uniyaml.core.McVersion;

/** pack.mcmeta for the virtual pack. */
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

    public static String resourceJson(String description) {
        return JsonWriter.write(sections(description, RESOURCE_FORMAT));
    }
}
