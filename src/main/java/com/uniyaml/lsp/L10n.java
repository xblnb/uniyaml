package com.uniyaml.lsp;

import java.util.Locale;

/** Language selection for the language server. */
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

    public static String tr(String zh, String en) {
        return LANG == Lang.EN ? en : zh;
    }

    public static String namesLanguage() {
        String forced = System.getProperty("uniyaml.lsp.names", "").trim().toLowerCase(Locale.ROOT);
        if (!forced.isEmpty()) {
            return forced;
        }
        return LANG == Lang.EN ? "en_us" : "zh_cn";
    }
}
