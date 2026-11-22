package com.uniyaml.core.recipe;

import com.uniyaml.core.SourceSpan;

/** Recipe filter used by `recipe_remove:` and patches. */
public record RecipeFilter(String id, String output, String input, String type, String mod,
                           boolean allowOrphans, SourceSpan span) {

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
