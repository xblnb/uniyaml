package com.uniyaml.core;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;

/**
 * 生成内容的稳定哈希。
 *
 * <p>用途：判断一次脚本重载是否真的改变了游戏数据。没变就不触发资源重载
 * （否则每次 {@code /reload} 都会多跑一轮），变了就追加一轮，
 * 让排在后面的原版监听器读到新内容。</p>
 */
public final class ContentHash {

    private ContentHash() {
    }

    public static String of(Map<String, String> files) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            files.entrySet().stream()
                    .sorted(Map.Entry.comparingByKey())
                    .forEach(entry -> {
                        digest.update(entry.getKey().getBytes(StandardCharsets.UTF_8));
                        digest.update((byte) 0);
                        digest.update(entry.getValue().getBytes(StandardCharsets.UTF_8));
                        digest.update((byte) 0);
                    });
            return HexFormat.of().formatHex(digest.digest());
        } catch (Exception e) {
            return Integer.toString(files.hashCode());
        }
    }
}
