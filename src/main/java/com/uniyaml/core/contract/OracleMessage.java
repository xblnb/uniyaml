package com.uniyaml.core.contract;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 从 DFU 的报错文本里抠出结构化信息。
 *
 * <p>不同版本的 DFU 文案不同，这里同时兼容：</p>
 * <ul>
 *   <li>旧版：{@code Missing required field: pattern}、{@code Unknown field: foo}；</li>
 *   <li>1.21.1 实测：{@code No key results in MapLike[{...}]; No key ingredients in ...}
 *       ——多个缺失字段用 {@code ; } 串起来。</li>
 * </ul>
 *
 * <p>匹配不上时探测会安全地放弃（返回空），而不是瞎猜。</p>
 */
public final class OracleMessage {

    private static final Pattern MISSING = Pattern.compile(
            "Missing required field:?\\s*([A-Za-z0-9_.-]+)"
                    + "|No key\\s+([A-Za-z0-9_.-]+)\\s+in\\b"
                    + "|missing key\\s+([A-Za-z0-9_.-]+)",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern UNKNOWN = Pattern.compile(
            "(?:Unknown|Unrecognized) (?:field|key):?\\s*([A-Za-z0-9_.-]+)"
                    + "|Found unknown (?:field|key):?\\s*([A-Za-z0-9_.-]+)",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern TYPE_WORDS = Pattern.compile(
            "Expected .* but got|expected .* got|Not a json|Failed to parse either|"
                    + "java\\.lang\\.ClassCastException|Invalid codec|DataFixer",
            Pattern.CASE_INSENSITIVE);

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
        if (!matcher.find()) {
            return Optional.empty();
        }
        for (int group = 1; group <= matcher.groupCount(); group++) {
            if (matcher.group(group) != null) {
                return Optional.of(matcher.group(group));
            }
        }
        return Optional.empty();
    }
}
