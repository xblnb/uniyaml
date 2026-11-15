package com.uniyaml.lsp;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** 打开中的文档（uri -> 文本），补全/悬停/跳转共用。 */
public final class LspDocuments {

    public static final Map<String, String> ALL = new ConcurrentHashMap<>();

    private LspDocuments() {
    }
}
