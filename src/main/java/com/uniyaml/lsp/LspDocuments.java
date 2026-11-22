package com.uniyaml.lsp;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Open documents by URI. */
public final class LspDocuments {

    public static final Map<String, String> ALL = new ConcurrentHashMap<>();

    private LspDocuments() {
    }
}
