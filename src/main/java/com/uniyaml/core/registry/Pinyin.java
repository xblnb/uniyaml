package com.uniyaml.core.registry;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * 汉字 → 拼音（无声调）。资源来自 {@code /uniyaml-pinyin.tsv}，约 2 万个常用字。
 *
 * <p>用于"输入 boli / bl 也能搜到玻璃"。拼音表是一次性生成的静态数据，
 * 运行时不依赖任何第三方库。</p>
 */
public final class Pinyin {

    private static volatile Map<Character, String> table;

    private Pinyin() {
    }

    /** 全拼，小写，非汉字字符原样保留（英文名可混搜）。 */
    public static String full(String text) {
        return convert(text, false);
    }

    /** 首字母，例如 玻璃 → bl，安山合金 → ashj。 */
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
                // 没有拼音表就退化成"只按中文/英文名搜"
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
            // 离线 CLI 没有资源目录时忽略
        }
        return null;
    }
}
