package com.uniyaml.core.contract;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 从 DFU 的报错文本里抠出结构化信息。
 *
 * <p>探测能不能自动化，取决于错误信息是否可解析。DFU 会给出形如
 * {@code Missing required field: pattern}、{@code Unknown field: foo}、
 * {@code Expected ... but got ...} 的文本，这里只做最小限度的模式匹配——
 * 匹配不上时探测会安全地放弃（返回 {@link Optional#empty()}），而不是瞎猜。</p>
 */
public final class OracleMessage {

    private static final Pattern MISSING =
            Pattern.compile("Missing required field:?\\s*([A-Za-z0-9_]+)");
    private static final Pattern UNKNOWN =
            Pattern.compile("(?:Unknown|Unrecognized) field:?\\s*([A-Za-z0-9_]+)");
    private static final Pattern TYPE_WORDS = Pattern.compile("Expected .* but got|expected .* got");

    private OracleMessage() {
    }

    public static Optional<String> missingField(String error) {
        return firstGroup(MISSING, error);
    }

    public static Optional<String> unknownField(String error) {
        return firstGroup(UNKNOWN, error);
    }

    public static boolean isTypeError(String error) {
        return error != null && TYPE_WORDS.matcher(error).find();
    }

    private static Optional<String> firstGroup(Pattern pattern, String error) {
        if (error == null) {
            return Optional.empty();
        }
        Matcher matcher = pattern.matcher(error);
        return matcher.find() ? Optional.of(matcher.group(1)) : Optional.empty();
    }
}
