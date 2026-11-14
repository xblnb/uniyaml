package com.uniyaml.core.vars;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * 玩家级持久变量：按 UUID 分开存，用于个人进度、签到次数、冷却。
 *
 * <p>和全局 {@link Variables} 一样只存数值；键是玩家 UUID 字符串（带连字符）。</p>
 */
public final class PlayerVariables {

    public static final PlayerVariables INSTANCE = new PlayerVariables();

    private final Map<String, Map<String, Double>> values = new LinkedHashMap<>();

    public double get(String uuid, String name) {
        Map<String, Double> player = values.get(uuid);
        if (player == null) {
            return 0.0;
        }
        Double value = player.get(name);
        return value == null ? 0.0 : value;
    }

    public void set(String uuid, String name, double value) {
        values.computeIfAbsent(uuid, key -> new LinkedHashMap<>()).put(name, value);
    }

    public void add(String uuid, String name, double delta) {
        set(uuid, name, get(uuid, name) + delta);
    }

    /** 供表达式求值用：{@code pvar.<name>}。 */
    public Map<String, Object> asEvaluationValues(String uuid) {
        Map<String, Object> result = new LinkedHashMap<>();
        Map<String, Double> player = values.get(uuid);
        if (player != null) {
            player.forEach((name, value) -> result.put("pvar." + name, value));
        }
        return result;
    }

    public int playerCount() {
        return values.size();
    }

    /** 用另一份数据整体替换（载入存档时用）。 */
    public void restore(PlayerVariables other) {
        values.clear();
        other.values.forEach((uuid, player) -> values.put(uuid, new LinkedHashMap<>(player)));
    }

    public void clear() {
        values.clear();
    }

    public String toJson() {
        StringBuilder out = new StringBuilder("{\n");
        var uuids = new TreeMap<>(values).keySet().stream().toList();
        for (int i = 0; i < uuids.size(); i++) {
            String uuid = uuids.get(i);
            out.append("  \"").append(uuid).append("\": {");
            Map<String, Double> player = new TreeMap<>(values.get(uuid));
            int j = 0;
            for (var entry : player.entrySet()) {
                if (j++ > 0) {
                    out.append(", ");
                }
                double value = entry.getValue();
                out.append('"').append(entry.getKey()).append("\": ")
                        .append(value == Math.floor(value) ? String.valueOf((long) value) : String.valueOf(value));
            }
            out.append('}');
            if (i < uuids.size() - 1) {
                out.append(',');
            }
            out.append('\n');
        }
        out.append('}');
        return out.toString();
    }

    @SuppressWarnings("unchecked")
    public static PlayerVariables fromJson(String json) {
        PlayerVariables variables = new PlayerVariables();
        if (json == null || json.isBlank()) {
            return variables;
        }
        Object parsed = com.uniyaml.core.contract.ContractValidator.read(json);
        if (!(parsed instanceof Map<?, ?> root)) {
            return variables;
        }
        root.forEach((uuid, player) -> {
            if (player instanceof Map<?, ?> map) {
                map.forEach((name, value) -> {
                    if (value instanceof Number number) {
                        variables.set(String.valueOf(uuid), String.valueOf(name), number.doubleValue());
                    }
                });
            }
        });
        return variables;
    }
}
