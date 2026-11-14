package com.uniyaml.core.recipe;

import com.uniyaml.core.SourceSpan;

/**
 * 一条移除过滤条件。
 *
 * <p>语义：同一个过滤条件里的字段是「与」，多个过滤条件之间是「或」——
 * 任意一条匹配就移除。</p>
 *
 * <pre>
 * recipe_remove:
 *   - id: minecraft:torch          # 精确 id
 *   - output: minecraft:chest      # 产物是箱子
 *     type: minecraft:crafting_shaped
 *   - input: minecraft:stick       # 任意输入里有木棍
 *   - mod: create                  # 该命名空间下的全部配方
 * </pre>
 */
public record RecipeFilter(String id, String output, String input, String type, String mod,
                           boolean allowOrphans, SourceSpan span) {

    /** 默认写法：删除影响会提示"失去唯一来源"。 */
    public RecipeFilter(String id, String output, String input, String type, String mod,
                        SourceSpan span) {
        this(id, output, input, type, mod, false, span);
    }

    public boolean matches(RecipeView view) {
        if (id != null && !id.equals(view.id())) {
            return false;
        }
        if (mod != null && !view.id().startsWith(mod + ":")) {
            return false;
        }
        if (type != null && !type.equals(view.type())) {
            return false;
        }
        if (output != null && !view.outputs().contains(output)) {
            return false;
        }
        if (input != null && !view.inputs().contains(input)) {
            return false;
        }
        return true;
    }

    public String describe() {
        StringBuilder text = new StringBuilder();
        append(text, "id", id);
        append(text, "mod", mod);
        append(text, "type", type);
        append(text, "output", output);
        append(text, "input", input);
        return text.toString();
    }

    /** 用于内容哈希：过滤条件变了也要触发重载。 */
    public String signature() {
        return String.join(",", nullSafe(id), nullSafe(mod), nullSafe(type),
                nullSafe(output), nullSafe(input), String.valueOf(allowOrphans));
    }

    private static void append(StringBuilder text, String key, String value) {
        if (value == null) {
            return;
        }
        if (!text.isEmpty()) {
            text.append(' ');
        }
        text.append(key).append('=').append(value);
    }

    private static String nullSafe(String value) {
        return value == null ? "" : value;
    }
}
