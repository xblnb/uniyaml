package com.uniyaml.core.registry;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/** Chinese pinyin index for fuzzy search. */
public final class Pinyin {

    private static volatile Map<Character, String> table;

    private Pinyin() {
    }

    public static String full(String text) {
        return convert(text, false);
    }

    public static String initials(String text) {
        return convert(text, true);
    }

    private static String convert(String text, boolean firstOnly) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        Map<Character, String> map = table();
        StringBuilder out = new StringBuilder(text.length() * 2);
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            String pinyin = map.get(c);
            if (pinyin != null) {
                out.append(firstOnly ? pinyin.charAt(0) : pinyin);
                continue;
            }
            if (Character.isLetterOrDigit(c)) {
                out.append(Character.toLowerCase(c));
            }
        }
        return out.toString();
    }

    private static Map<Character, String> table() {
        Map<Character, String> current = table;
        if (current != null) {
            return current;
        }
        synchronized (Pinyin.class) {
            if (table != null) {
                return table;
            }
            Map<Character, String> loaded = new HashMap<>(25_000);
            try (InputStream stream = open()) {
                if (stream != null) {
                    try (BufferedReader reader = new BufferedReader(
                            new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = reader.readLine()) != null) {
                            int tab = line.indexOf('\t');
                            if (tab == 1 && line.length() > 2) {
                                loaded.put(line.charAt(0), line.substring(2).trim());
                            }
                        }
                    }
                }
            } catch (Exception ignored) {
            }
            table = loaded;
            return loaded;
        }
    }

    private static InputStream open() {
        InputStream stream = Pinyin.class.getResourceAsStream("/uniyaml-pinyin.tsv");
        if (stream != null) {
            return stream;
        }
        try {
            java.nio.file.Path fallback = java.nio.file.Path.of(
                    "src/main/resources/uniyaml-pinyin.tsv");
            if (java.nio.file.Files.isRegularFile(fallback)) {
                return java.nio.file.Files.newInputStream(fallback);
            }
        } catch (Exception ignored) {
        }
        return null;
    }
}
