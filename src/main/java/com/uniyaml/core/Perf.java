package com.uniyaml.core;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tiny counters for the work we do every tick (or once per reload), so {@code /uniyaml perf}
 * can answer "is the stutter ours" with numbers instead of a guess.
 */
public final class Perf {

    private static final Map<String, long[]> SAMPLES = new ConcurrentHashMap<>();

    private Perf() {
    }

    public static void record(String key, long nanos) {
        long[] sample = SAMPLES.computeIfAbsent(key, unused -> new long[3]);
        synchronized (sample) {
            sample[0] += nanos;
            sample[1]++;
            if (nanos > sample[2]) {
                sample[2] = nanos;
            }
        }
    }

    public static Map<String, long[]> snapshot() {
        return Map.copyOf(SAMPLES);
    }

    public static void reset() {
        SAMPLES.clear();
    }

    /** Average of one key in nanoseconds, or 0 when nothing was sampled. */
    public static long average(String key) {
        long[] sample = SAMPLES.get(key);
        return sample == null || sample[1] == 0 ? 0 : sample[0] / sample[1];
    }

    public static long max(String key) {
        long[] sample = SAMPLES.get(key);
        return sample == null ? 0 : sample[2];
    }

    public static long count(String key) {
        long[] sample = SAMPLES.get(key);
        return sample == null ? 0 : sample[1];
    }

    public static String format(long nanos) {
        if (nanos < 1_000_000) {
            return String.format(Locale.ROOT, "%.1f us", nanos / 1_000.0);
        }
        return String.format(Locale.ROOT, "%.2f ms", nanos / 1_000_000.0);
    }
}
