package com.uniyaml.core.event;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 一个可订阅的事件。
 *
 * @param id            脚本里写的名字，例如 {@code player.logged_in}
 * @param properties    暴露给条件表达式的只读属性（点分名）
 * @param sampleValues  dry-run 用的示例值，同时用于文档展示
 */
public record EventSpec(String id, String doc, boolean cancellable,
                        List<PropertySpec> properties, Map<String, Object> sampleValues) {

    public static EventSpec of(String id, String doc, boolean cancellable,
                               List<PropertySpec> properties, Map<String, Object> sampleValues) {
        return new EventSpec(id, doc, cancellable, List.copyOf(properties), Map.copyOf(sampleValues));
    }

    public Map<String, PropertySpec> propertyMap() {
        Map<String, PropertySpec> map = new LinkedHashMap<>();
        properties.forEach(property -> map.put(property.name(), property));
        return map;
    }
}
