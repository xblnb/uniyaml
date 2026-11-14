package com.uniyaml.core;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import java.util.TreeMap;

/**
 * 生成内容的清单：每个资源路径的 SHA-256 + 整体哈希。
 *
 * <p>用途是<b>跨加载器一致性回归</b>：同一批脚本在 NeoForge 与 Fabric 上跑完，
 * 两边的清单应当逐字节相同。它也能用来判断"这次重载到底改没改东西"。</p>
 */
public final class ContentManifest {

    private ContentManifest() {
    }

    public static String of(Map<String, String> files, String filterSignature) {
        StringBuilder out = new StringBuilder();
        out.append("{\n  \"hash\": \"").append(ContentHash.of(files)).append("\",\n");
        out.append("  \"filters\": \"").append(escape(filterSignature == null ? "" : filterSignature))
                .append("\",\n");
        out.append("  \"files\": {\n");

        var sorted = new TreeMap<>(files);
        int index = 0;
        for (var entry : sorted.entrySet()) {
            out.append("    \"").append(escape(entry.getKey())).append("\": \"")
                    .append(sha256(entry.getValue())).append('"');
            if (++index < sorted.size()) {
                out.append(',');
            }
            out.append('\n');
        }

        out.append("  }\n}");
        return out.toString();
    }

    public static String sha256(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            return Integer.toHexString(text.hashCode());
        }
    }

    private static String escape(String text) {
        return text.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
