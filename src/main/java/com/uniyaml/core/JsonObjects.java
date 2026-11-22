package com.uniyaml.core;

import java.util.LinkedHashMap;
import java.util.Map;

/** Helpers that build insertion-ordered maps. */
public final class JsonObjects {

    private JsonObjects() {
    }

    public static Map<String, Object> object(Object... pairs) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            result.put(String.valueOf(pairs[i]), pairs[i + 1]);
        }
        return result;
    }
}
