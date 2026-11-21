package com.uniyaml.core;

import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 脚本生成的数据包内容（内存中），供后续的虚拟 {@code PackResources} 读取。
 *
 * <p>两类条目：</p>
 * <ul>
 *   <li><b>来源文件</b>：该文件被重载时按来源清理；</li>
 *   <li><b>聚合产物</b>（source 为 null）：标签、lang 等跨文件合并的结果，每次重载整体重建。</li>
 * </ul>
 */
public final class ScriptData {

    public static final ScriptData INSTANCE = new ScriptData();

    private final Map<String, Entry> files = Collections.synchronizedMap(new LinkedHashMap<>());

    /** 内容版本号：资源包用它判断是否需要重建索引。 */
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

    /** 跨文件聚合出来的产物：不归属任何单个文件。 */
    public void putGenerated(String path, String json) {
        files.put(path, new Entry(null, json));
        version.incrementAndGet();
    }

    /** 清掉某个脚本文件之前生成的所有产物（该文件被重载或被删掉时调用）。 */
    public void clearSource(Path source) {
        synchronized (files) {
            files.entrySet().removeIf(entry -> source.equals(entry.getValue().source()));
        }
        version.incrementAndGet();
    }

    /** 清掉跨文件聚合产物，重算前调用。 */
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

    /** 路径 → 条目（带来源文件），用于把校验结果映射回具体脚本。 */
    public Map<String, Entry> entries() {
        synchronized (files) {
            return new LinkedHashMap<>(files);
        }
    }

    public int size() {
        return files.size();
    }
}
