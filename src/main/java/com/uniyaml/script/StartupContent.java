package com.uniyaml.script;

import com.uniyaml.core.content.ContentBootstrap;

/** Items/blocks collected before registry freeze. */
public final class StartupContent {

    private static ContentBootstrap.Content content =
            new ContentBootstrap.Content(java.util.Map.of(), java.util.Map.of(), java.util.List.of(),
                    java.util.List.of());

    private StartupContent() {
    }

    public static void set(ContentBootstrap.Content loaded) {
        content = loaded;
    }

    public static ContentBootstrap.Content get() {
        return content;
    }
}
