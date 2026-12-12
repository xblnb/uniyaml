package com.uniyaml.core.function;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.uniyaml.core.Docs;

/**
 * The closed table of compile-time functions.
 *
 * <p>Closed on purpose: users cannot add functions, because a user-defined function would bring
 * recursion and with it an undecidable output size - and the whole point of evaluating calls at
 * compile time is that the compiler always knows what a script produces.
 */
public final class FunctionRegistry {

    public static final FunctionRegistry INSTANCE = new FunctionRegistry();

    private final Map<String, FunctionSpec> functions = new LinkedHashMap<>();

    private FunctionRegistry() {
        // ---------------------------------------------------------------- strings
        register(new FunctionSpec("upper", List.of(ParamSpec.string("text")), ValueType.STRING,
                "转成大写：upper(\"AbC\") = \"ABC\"",
                "Upper case: upper(\"AbC\") = \"ABC\"",
                args -> text(args.get(0)).toUpperCase(Locale.ROOT)));

        register(new FunctionSpec("lower", List.of(ParamSpec.string("text")), ValueType.STRING,
                "转成小写：lower(\"AbC\") = \"abc\"",
                "Lower case: lower(\"AbC\") = \"abc\"",
                args -> text(args.get(0)).toLowerCase(Locale.ROOT)));

        register(new FunctionSpec("replace",
                List.of(ParamSpec.string("text"), ParamSpec.string("from"), ParamSpec.string("to")),
                ValueType.STRING,
                "替换全部出现的子串：replace(\"a_b\", \"_\", \"/\") = \"a/b\"",
                "Replace every occurrence: replace(\"a_b\", \"_\", \"/\") = \"a/b\"",
                args -> text(args.get(0)).replace(text(args.get(1)), text(args.get(2)))));

        register(new FunctionSpec("pad",
                List.of(ParamSpec.string("text"), ParamSpec.integer("width", 1, 256),
                        ParamSpec.string("fill", " ")),
                ValueType.STRING,
                "右侧补到指定宽度（超长原样返回）：pad(\"7\", 3, \"0\") = \"700\"",
                "Pad on the right to a width (already longer is unchanged): pad(\"7\", 3, \"0\") = \"700\"",
                args -> {
                    String source = text(args.get(0));
                    int width = number(args.get(1));
                    String fill = text(args.get(2));
                    if (fill.isEmpty()) {
                        throw new IllegalArgumentException(Docs.fmt("`fill` 不能是空字符串",
                                "`fill` must not be an empty string"));
                    }
                    StringBuilder out = new StringBuilder(source);
                    while (out.length() < width) {
                        out.append(fill);
                    }
                    return out.toString();
                }));

        register(new FunctionSpec("join",
                List.of(ParamSpec.list("values"), ParamSpec.string("separator", ",")), ValueType.STRING,
                "把字符串列表拼起来：join([\"a\",\"b\"], \"+\") = \"a+b\"",
                "Join a list of strings: join([\"a\",\"b\"], \"+\") = \"a+b\"",
                args -> {
                    String separator = text(args.get(1));
                    List<Object> values = list(args.get(0));
                    List<String> parts = new ArrayList<>(values.size());
                    for (Object value : values) {
                        parts.add(text(value));
                    }
                    return String.join(separator, parts);
                }));

        register(new FunctionSpec("str", List.of(ParamSpec.string("value")), ValueType.STRING,
                "任何值转成文本（主要在参数是整数时用）",
                "Turn any value into text (mainly for integer arguments)",
                args -> text(args.get(0))));

        register(new FunctionSpec("len", List.of(ParamSpec.string("text")), ValueType.INT,
                "字符串长度：len(\"ruby\") = 4",
                "String length: len(\"ruby\") = 4",
                args -> text(args.get(0)).length()));

        // ---------------------------------------------------------------- shapes
        register(new FunctionSpec("ring",
                List.of(ParamSpec.integer("radius", 1, 16), ParamSpec.string("symbol"),
                        ParamSpec.integer("thickness", 1, 8, 1),
                        ParamSpec.string("center", " ")),
                ValueType.STRING_LIST,
                "方环的一层，边长 2*radius+1：ring(2, \"R\") = 5x5 的框，中间空；center 填正中央那一格",
                "One square ring layer, side 2*radius+1: ring(2, \"R\") is a 5x5 frame with a hole; center fills the single middle cell",
                args -> ShapeFunctions.ring(number(args.get(0)), text(args.get(1)),
                        number(args.get(2)), text(args.get(3)))));

        register(new FunctionSpec("plate",
                List.of(ParamSpec.integer("width", 1, 32), ParamSpec.integer("depth", 1, 32),
                        ParamSpec.string("symbol")),
                ValueType.STRING_LIST,
                "实心的一层：plate(3, 2, \"C\") 是 3x2 的两行字符",
                "One solid layer: plate(3, 2, \"C\") is two rows of three characters",
                args -> ShapeFunctions.plate(number(args.get(0)), number(args.get(1)),
                        text(args.get(2)))));

        register(new FunctionSpec("box",
                List.of(ParamSpec.integer("width", 1, 32), ParamSpec.integer("height", 1, 32),
                        ParamSpec.integer("depth", 1, 32), ParamSpec.string("symbol"),
                        ParamSpec.bool("hollow", true)),
                ValueType.STRING_LIST,
                "多层外壳：box(3, 2, 3, \"C\") 是 2 层、每层 3 行的空心方盒；hollow: false 是实心",
                "A multi-layer shell: box(3, 2, 3, \"C\") is a hollow 3x2x3 box; hollow: false fills it",
                args -> ShapeFunctions.box(number(args.get(0)), number(args.get(1)),
                        number(args.get(2)), text(args.get(3)), (Boolean) args.get(4))));

        register(new FunctionSpec("repeat",
                List.of(ParamSpec.string("layer"), ParamSpec.integer("times", 1, 32)),
                ValueType.STRING_LIST,
                "把同一层重复 n 次：repeat(\"CCC\", 3) 得到 3 层高",
                "Repeat one layer n times: repeat(\"CCC\", 3) gives three layers",
                args -> ShapeFunctions.repeat(text(args.get(0)), number(args.get(1)))));
    }

    private void register(FunctionSpec spec) {
        functions.put(spec.name(), spec);
    }

    public Optional<FunctionSpec> get(String name) {
        return Optional.ofNullable(functions.get(name));
    }

    public List<FunctionSpec> all() {
        return List.copyOf(functions.values());
    }

    public Set<String> ids() {
        return functions.keySet();
    }

    /** Names that are close to {@code name}, for "did you mean" hints. */
    public Optional<String> closest(String name) {
        return com.uniyaml.core.Suggestions.closest(name, functions.keySet());
    }

    // ---------------------------------------------------------------- argument helpers

    private static String text(Object value) {
        if (value instanceof String text) {
            return text;
        }
        if (value instanceof Integer || value instanceof Long || value instanceof Boolean) {
            return String.valueOf(value);
        }
        throw new IllegalArgumentException(Docs.fmt("参数必须是字符串或数字",
                "The argument must be a string or a number"));
    }

    private static int number(Object value) {
        if (value instanceof Integer number) {
            return number;
        }
        if (value instanceof Long number) {
            return number.intValue();
        }
        throw new IllegalArgumentException(Docs.fmt("参数必须是整数", "The argument must be an integer"));
    }

    @SuppressWarnings("unchecked")
    private static List<Object> list(Object value) {
        if (value instanceof List<?> items) {
            return (List<Object>) items;
        }
        throw new IllegalArgumentException(Docs.fmt("参数必须是字符串列表",
                "The argument must be a list of strings"));
    }
}
