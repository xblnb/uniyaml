package com.uniyaml.core.event;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.uniyaml.core.FieldSpec;

/** One event action and its fields. */
public record ActionSpec(String id, String doc, Map<String, FieldSpec> fields) {

    public static ActionSpec of(String id, String doc, FieldSpec... fields) {
        Map<String, FieldSpec> map = new LinkedHashMap<>();
        for (FieldSpec field : fields) {
            map.put(field.name(), field);
        }
        // Keep order: the "available fields" hint must be stable.
        return new ActionSpec(id, com.uniyaml.core.Docs.tr(doc), java.util.Collections.unmodifiableMap(map));
    }

    public List<String> fieldNames() {
        return List.copyOf(fields.keySet());
    }
}
