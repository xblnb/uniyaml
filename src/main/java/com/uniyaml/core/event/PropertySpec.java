package com.uniyaml.core.event;

/** 事件暴露给脚本的一个只读属性。 */
public record PropertySpec(String name, ExprType type, String doc) {
}
