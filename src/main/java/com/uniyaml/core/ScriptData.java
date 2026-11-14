package com.uniyaml.core;

import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 脚本生成的数据包内容（内存中），供后续的虚拟 {@code PackResources} 读取。
 *
 * <p>按来源文件分组，重载时只清掉该文件的产物，不会误伤别的脚本。</p>
 */
public final class ScriptData {

    public static final ScriptData INSTANCE = new ScriptData();

    private final Map<String, Entry> files = Collections.synchronizedMap(new LinkedHashMap<>());

    private ScriptData() {
    }

    public record Entry(Path source, String json) {
    }

    public void put(Path source, String path, String json) {
        files.put(path, new Entry(source, json));
    }

    /** 清掉某个脚本文件之前生成的所有产物（该文件被重载或被删掉时调用）。 */
    public void clearSource(Path source) {
        files.entrySet().removeIf(entry -> entry.getValue().source().equals(source));
    }

    public void clear() {
        files.clear();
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

    public int size() {
        return files.size();
    }
}
