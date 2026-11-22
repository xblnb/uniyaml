package com.uniyaml.core;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import java.util.TreeMap;

/** Manifest of generated content: path, hash and phase for every file. */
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
