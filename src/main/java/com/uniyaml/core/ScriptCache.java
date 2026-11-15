package com.uniyaml.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collection;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;

/**
 * 编译缓存：按「修改时间 + 大小」快速命中，再按内容哈希兜底。
 *
 * <p>两条命中路径对应两种真实场景：</p>
 * <ul>
 *   <li>没动过的文件——时间戳/大小都没变，连读取都省了；</li>
 *   <li>编辑器"保存了但内容没变"（格式化工具、touch）——时间戳变了但哈希一致，复用旧结果。</li>
 * </ul>
 *
 * <p>这是把 <code>/uniyaml reload</code> 压到毫秒级的基础：一次只重编译真正改过的文件。</p>
 */
public final class ScriptCache {

    private record Entry(long modified, long size, String hash, CompiledScript script) {
    }

    private final DirectiveRegistry registry;
    private ScriptCompiler compiler;
    private final Map<Path, Entry> entries = new HashMap<>();

    private int hits;
    private int misses;

    public ScriptCache(DirectiveRegistry registry) {
        this.registry = registry;
        this.compiler = new ScriptCompiler(registry);
    }

    /** 模板变了会影响所有文件的编译结果，因此必须清空缓存。 */
    public void useTemplates(com.uniyaml.core.template.TemplateStore templates) {
        this.compiler = new ScriptCompiler(registry).withTemplates(templates);
        this.entries.clear();
    }

    public CompiledScript compile(Path path) throws IOException {
        long modified = Files.getLastModifiedTime(path).toMillis();
        long size = Files.size(path);

        Entry entry = entries.get(path);
        if (entry != null && entry.modified == modified && entry.size == size) {
            hits++;
            return entry.script();
        }

        String text = Files.readString(path, StandardCharsets.UTF_8);
        String hash = sha256(text);

        if (entry != null && entry.hash().equals(hash)) {
            // 内容没变，只更新文件元信息，避免下次又读一遍
            entries.put(path, new Entry(modified, size, hash, entry.script()));
            hits++;
            return entry.script();
        }

        misses++;
        CompiledScript compiled = compiler.compile(new SourceFile(path, text));
        entries.put(path, new Entry(modified, size, hash, compiled));
        return compiled;
    }

    /** 全量重载后丢弃已删除文件的缓存，避免旧结果占内存。 */
    public void retainOnly(Collection<Path> paths) {
        entries.keySet().retainAll(paths);
    }

    public int hits() {
        return hits;
    }

    public int misses() {
        return misses;
    }

    public void resetStats() {
        hits = 0;
        misses = 0;
    }

    public int size() {
        return entries.size();
    }

    private static String sha256(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            // 理论上不会发生；退化成按长度比较，至少不会崩
            return Integer.toString(text.length());
        }
    }
}
