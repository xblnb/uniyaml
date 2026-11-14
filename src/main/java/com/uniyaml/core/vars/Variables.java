package com.uniyaml.core.vars;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 持久变量：跨事件、跨重载、跨重启都保留的全局键值（数值）。
 *
 * <p>只支持数值：定位是计数器、进度、冷却，而不是通用状态容器。
 * 需要字符串的场景应该用数据包或后续的玩家数据。</p>
 *
 * <p>刻意不依赖 Minecraft：序列化、求值语义都能离线测。</p>
 */
public final class Variables {

    /** 全局实例：一个服务器进程一份，持久化由 {@code VariableStore} 负责。 */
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

    /** 供表达式求值用：把变量铺成 {@code vars.<name>} 前缀的键。 */
    public Map<String, Object> asEvaluationValues() {
        Map<String, Object> result = new LinkedHashMap<>();
        values.forEach((name, value) -> result.put("vars." + name, value));
        return result;
    }

    /** 规范 JSON（键排序，便于 diff 与稳定存储）。 */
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

    /** 解析 {@link #toJson()} 的输出；容错为"读不懂就当空"。 */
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
