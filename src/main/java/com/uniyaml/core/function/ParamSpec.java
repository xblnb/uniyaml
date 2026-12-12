package com.uniyaml.core.function;

import com.uniyaml.core.Docs;

/**
 * One parameter of a compile-time function.
 *
 * <p>{@code min}/{@code max} are inclusive bounds for {@link ValueType#INT} and default to the
 * whole int range; a bound keeps every expansion finite, which is what makes it safe to evaluate
 * a call while the user types.
 */
public record ParamSpec(String name, ValueType type, boolean required, Object fallback,
                        int min, int max) {

    public static ParamSpec string(String name) {
        return new ParamSpec(name, ValueType.STRING, true, null, Integer.MIN_VALUE, Integer.MAX_VALUE);
    }

    public static ParamSpec string(String name, String fallback) {
        return new ParamSpec(name, ValueType.STRING, false, fallback, Integer.MIN_VALUE, Integer.MAX_VALUE);
    }

    public static ParamSpec integer(String name, int min, int max) {
        return new ParamSpec(name, ValueType.INT, true, null, min, max);
    }

    public static ParamSpec integer(String name, int min, int max, Integer fallback) {
        return new ParamSpec(name, ValueType.INT, false, fallback, min, max);
    }

    public static ParamSpec bool(String name) {
        return new ParamSpec(name, ValueType.BOOL, true, null, Integer.MIN_VALUE, Integer.MAX_VALUE);
    }

    public static ParamSpec bool(String name, boolean fallback) {
        return new ParamSpec(name, ValueType.BOOL, false, fallback, Integer.MIN_VALUE, Integer.MAX_VALUE);
    }

    public static ParamSpec list(String name) {
        return new ParamSpec(name, ValueType.STRING_LIST, true, null, Integer.MIN_VALUE, Integer.MAX_VALUE);
    }

    /** {@code "radius: int 1..16"} - used by hover, completion detail and diagnostics. */
    public String describe() {
        StringBuilder text = new StringBuilder(name).append(": ").append(type.label());
        if (type == ValueType.INT && (min != Integer.MIN_VALUE || max != Integer.MAX_VALUE)) {
            text.append(' ').append(min).append("..").append(max);
        }
        if (!required) {
            text.append('?');
        }
        return text.toString();
    }

    public String doc() {
        return Docs.fmt("参数 " + name, "Parameter " + name);
    }
}
