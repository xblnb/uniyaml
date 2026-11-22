package com.uniyaml.core;

import java.util.List;

/** Load phase of a directive (startup vs datapack reload). */
public enum Phase {

    STARTUP,
    DATA,
    RUNTIME;

    public static final List<String> STARTUP_DIRECTIVES = List.of("items", "blocks", "worldgen");
    public static final List<String> DATA_DIRECTIVES = List.of("recipes", "recipe_remove",
            "recipes_patch", "tags", "datapack", "generate", "assert", "topology", "loot");

    public static Phase of(String directive) {
        if (STARTUP_DIRECTIVES.contains(directive)) {
            return STARTUP;
        }
        if (DATA_DIRECTIVES.contains(directive)) {
            return DATA;
        }
        return RUNTIME;
    }

    public String label() {
        return switch (this) {
            case STARTUP -> "启动期（需重启）";
            case DATA -> "数据期（可热重载）";
            case RUNTIME -> "运行期（热重载）";
        };
    }

    public String folder() {
        return switch (this) {
            case STARTUP -> "startup";
            case DATA -> "server";
            case RUNTIME -> "server";
        };
    }
}
