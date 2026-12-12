package com.uniyaml.core.event;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** One event and the properties it exposes. */
public record EventSpec(String id, String doc, boolean cancellable, Set<String> loaders,
                        List<PropertySpec> properties, Map<String, Object> sampleValues) {

    /** Kept short form; {@link #loadersFor} fills in the loader matrix. */
    public static EventSpec of(String id, String doc, boolean cancellable,
                               List<PropertySpec> properties, Map<String, Object> sampleValues) {
        return of(id, doc, cancellable, true, properties, sampleValues);
    }

    public static EventSpec of(String id, String doc, boolean cancellable, boolean wired,
                               List<PropertySpec> properties, Map<String, Object> sampleValues) {
        return of(id, doc, cancellable, wired ? Set.of("neoforge") : Set.of(), properties,
                sampleValues);
    }

    public static EventSpec of(String id, String doc, boolean cancellable, Set<String> loaders,
                               List<PropertySpec> properties, Map<String, Object> sampleValues) {
        return new EventSpec(id, com.uniyaml.core.Docs.tr(doc), cancellable, Set.copyOf(loaders),
                localize(properties), Map.copyOf(sampleValues));
    }

    private static List<PropertySpec> localize(List<PropertySpec> properties) {
        List<PropertySpec> result = new java.util.ArrayList<>();
        for (PropertySpec property : properties) {
            result.add(new PropertySpec(property.name(), property.type(),
                    com.uniyaml.core.Docs.tr(property.doc())));
        }
        return result;
    }

    /** True when at least one loader dispatches this event. */
    public boolean wired() {
        return !loaders.isEmpty();
    }

    /** True when the given loader dispatches this event. */
    public boolean supports(String loader) {
        return loaders.contains(loader);
    }

    public Map<String, PropertySpec> propertyMap() {
        Map<String, PropertySpec> map = new LinkedHashMap<>();
        properties.forEach(property -> map.put(property.name(), property));
        return map;
    }
}
