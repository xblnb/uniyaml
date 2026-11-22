package com.uniyaml.core.event;

/** One read-only event property. */
public record PropertySpec(String name, ExprType type, String doc) {
}
