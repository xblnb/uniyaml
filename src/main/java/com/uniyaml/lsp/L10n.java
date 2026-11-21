package com.uniyaml.lsp;

import java.util.Locale;

/**
 * 语言选择：{@code -Duniyaml.lsp.lang=en|zh}，缺省跟随系统语言（非中文一律英文）。
 *
 * <p>文案用显式的双语对（{@link #tr(String, String)}），不用 key 表：
 * 少一层间接、不会漂移，代码里直接读得出两种语言各自是什么。</p>
 *
 * <p>英文侧遵循 IDE 的通用说法（Completion / Diagnostic / Quick Fix / Run / Outline），
 * 不自造词。</p>
 */
public final class L10n {

    public enum Lang {
        EN, ZH
    }

    private static final Lang LANG = detect();

    private L10n() {
    }

    private static Lang detect() {
        String forced = System.getProperty("uniyaml.lsp.lang", "").trim().toLowerCase(Locale.ROOT);
        if (forced.startsWith("en")) {
            return Lang.EN;
        }
        if (forced.startsWith("zh")) {
            return Lang.ZH;
        }
        String language = Locale.getDefault().getLanguage();
        return "zh".equalsIgnoreCase(language) ? Lang.ZH : Lang.EN;
    }

    public static Lang lang() {
        return LANG;
    }

    public static boolean english() {
        return LANG == Lang.EN;
    }

    /** 英文环境取 {@code en}，否则取 {@code zh}。 */
    public static String tr(String zh, String en) {
        return LANG == Lang.EN ? en : zh;
    }

    /** 显示名用哪种语言：{@code -Duniyaml.lsp.names=zh_cn|en_us}，缺省跟随界面语言。 */
    public static String namesLanguage() {
        String forced = System.getProperty("uniyaml.lsp.names", "").trim().toLowerCase(Locale.ROOT);
        if (!forced.isEmpty()) {
            return forced;
        }
        return LANG == Lang.EN ? "en_us" : "zh_cn";
    }
}
