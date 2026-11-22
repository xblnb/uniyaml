package com.uniyaml.core.vars;

import java.util.LinkedHashMap;
import java.util.Map;

/** Persistent world variables. */
public final class Variables {

    public static final Variables INSTANCE = new Variables();

    private final Map<String, Double> values = new LinkedHashMap<>();

    public double get(String name) {
        Double value = values.get(name);
        return value == null ? 0.0 : value;
    }

    public boolean has(String name) {
        return values.containsKey(name);
    }

    public void set(String name, double value) {
        values.put(name, value);
    }

    public void add(String name, double delta) {
        values.put(name, get(name) + delta);
    }

    public Map<String, Double> snapshot() {
        return new LinkedHashMap<>(values);
    }

    public int size() {
        return values.size();
    }

    public void clear() {
        values.clear();
    }

    public Map<String, Object> asEvaluationValues() {
        Map<String, Object> result = new LinkedHashMap<>();
        values.forEach((name, value) -> result.put("vars." + name, value));
        return result;
    }

    public String toJson() {
        StringBuilder out = new StringBuilder("{\n");
        var names = values.keySet().stream().sorted().toList();
        for (int i = 0; i < names.size(); i++) {
            String name = names.get(i);
            double value = values.get(name);
            out.append("  \"").append(name).append("\": ");
            out.append(value == Math.floor(value) ? String.valueOf((long) value) : String.valueOf(value));
            if (i < names.size() - 1) {
                out.append(',');
            }
            out.append('\n');
        }
        out.append('}');
        return out.toString();
    }

    public static Variables fromJson(String json) {
        Variables variables = new Variables();
        if (json == null || json.isBlank()) {
            return variables;
        }
        Object parsed = com.uniyaml.core.contract.ContractValidator.read(json);
        if (!(parsed instanceof Map<?, ?> map)) {
            return variables;
        }
        map.forEach((key, value) -> {
            if (value instanceof Number number) {
                variables.set(String.valueOf(key), number.doubleValue());
            }
        });
        return variables;
    }
}
