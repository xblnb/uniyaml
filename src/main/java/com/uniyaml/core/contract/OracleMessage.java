package com.uniyaml.core.contract;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** One oracle verdict from the game. */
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
