package com.uniyaml.core;

import java.util.Collection;
import java.util.Optional;

/**
 * 拼写建议：把用户写的键和已知键做编辑距离比较，给出 did-you-mean。
 *
 * <p>这是降低摩擦最便宜的一招——大多数"写错"只是差一两个字母或大小写。</p>
 */
public final class Suggestions {

    private Suggestions() {
    }

    public static Optional<String> closest(String input, Collection<String> candidates) {
        String best = null;
        int bestDistance = Integer.MAX_VALUE;

        for (String candidate : candidates) {
            if (candidate.equals(input)) {
                return Optional.of(candidate);
            }
            int distance = levenshtein(input.toLowerCase(), candidate.toLowerCase());
            if (distance < bestDistance) {
                bestDistance = distance;
                best = candidate;
            }
        }

        if (best == null) {
            return Optional.empty();
        }
        int limit = Math.max(2, input.length() / 3);
        return bestDistance <= limit ? Optional.of(best) : Optional.empty();
    }

    static int levenshtein(String a, String b) {
        int[] previous = new int[b.length() + 1];
        int[] current = new int[b.length() + 1];

        for (int j = 0; j <= b.length(); j++) {
            previous[j] = j;
        }

        for (int i = 1; i <= a.length(); i++) {
            current[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                current[j] = Math.min(Math.min(current[j - 1] + 1, previous[j] + 1), previous[j - 1] + cost);
            }
            int[] swap = previous;
            previous = current;
            current = swap;
        }
        return previous[b.length()];
    }
}
