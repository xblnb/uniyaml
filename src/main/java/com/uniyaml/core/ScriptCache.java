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

/** Per-file compile cache keyed by content hash. */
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
            // Content unchanged: refresh mtime only, skip re-reading next time.
            entries.put(path, new Entry(modified, size, hash, entry.script()));
            hits++;
            return entry.script();
        }

        misses++;
        CompiledScript compiled = compiler.compile(new SourceFile(path, text));
        entries.put(path, new Entry(modified, size, hash, compiled));
        return compiled;
    }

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
            return Integer.toString(text.length());
        }
    }
}
