package com.uniyaml.core;

import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** The single source of generated content (path -> JSON) and its version. */
public final class ScriptData {

    public static final ScriptData INSTANCE = new ScriptData();

    private final Map<String, Entry> files = Collections.synchronizedMap(new LinkedHashMap<>());

    private final java.util.concurrent.atomic.AtomicInteger version =
            new java.util.concurrent.atomic.AtomicInteger();

    private ScriptData() {
    }

    public int version() {
        return version.get();
    }

    public record Entry(Path source, String json) {
    }

    public void put(Path source, String path, String json) {
        files.put(path, new Entry(source, json));
        version.incrementAndGet();
    }

    public void putGenerated(String path, String json) {
        files.put(path, new Entry(null, json));
        version.incrementAndGet();
    }

    public void clearSource(Path source) {
        synchronized (files) {
            files.entrySet().removeIf(entry -> source.equals(entry.getValue().source()));
        }
        version.incrementAndGet();
    }

    public void clearGenerated() {
        synchronized (files) {
            files.entrySet().removeIf(entry -> entry.getValue().source() == null);
        }
        version.incrementAndGet();
    }

    public void clear() {
        files.clear();
        version.incrementAndGet();
    }

    public String json(String path) {
        Entry entry = files.get(path);
        return entry == null ? null : entry.json();
    }

    public Map<String, String> paths() {
        Map<String, String> snapshot = new LinkedHashMap<>();
        synchronized (files) {
            files.forEach((path, entry) -> snapshot.put(path, entry.json()));
        }
        return snapshot;
    }

    public Map<String, Entry> entries() {
        synchronized (files) {
            return new LinkedHashMap<>(files);
        }
    }

    public int size() {
        return files.size();
    }
}
