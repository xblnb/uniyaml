package com.uniyaml.core.pack;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/** In-memory index of the virtual datapack. */
public final class PackIndex {

    public enum Kind {
        DATA("data"),
        RESOURCES("assets");

        private final String directory;

        Kind(String directory) {
            this.directory = directory;
        }

        public String directory() {
            return directory;
        }
    }

    private final Map<String, byte[]> files;

    private PackIndex(Map<String, byte[]> files) {
        this.files = files;
    }

    public static PackIndex of(Map<String, String> contents) {
        Map<String, byte[]> files = new LinkedHashMap<>();
        contents.forEach((path, text) -> files.put(path, text.getBytes(StandardCharsets.UTF_8)));
        return new PackIndex(files);
    }

    public int size() {
        return files.size();
    }

    public Map<String, byte[]> rootFiles() {
        Map<String, byte[]> result = new LinkedHashMap<>();
        files.forEach((path, bytes) -> {
            if (!path.startsWith("data/") && !path.startsWith("assets/")) {
                result.put(path, bytes);
            }
        });
        return result;
    }

    public Set<String> namespaces(Kind kind) {
        String prefix = kind.directory() + "/";
        Set<String> result = new LinkedHashSet<>();
        for (String path : files.keySet()) {
            if (!path.startsWith(prefix)) {
                continue;
            }
            int slash = path.indexOf('/', prefix.length());
            if (slash > prefix.length()) {
                result.add(path.substring(prefix.length(), slash));
            }
        }
        return result;
    }

    public byte[] resource(Kind kind, String namespace, String path) {
        return files.get(kind.directory() + "/" + namespace + "/" + path);
    }

    /**
     * Lists resources under a directory.
     *
     * <p>Keys are paths relative to the namespace root (directory included), e.g.
     * {@code tags/item/gems.json}. That is exactly what {@code PackResources.ResourceOutput}
     * expects and what vanilla {@code FilePackResources} does;
     * {@code FileToIdConverter} strips the directory prefix itself.</p>
     *
     * @param directory namespace-relative directory, empty for everything
     * @return namespace-relative path -> content
     */
    public Map<String, byte[]> list(Kind kind, String namespace, String directory) {
        String prefix = kind.directory() + "/" + namespace + "/";
        String sub = directory.isEmpty() ? "" : directory + "/";

        Map<String, byte[]> result = new LinkedHashMap<>();
        files.forEach((path, bytes) -> {
            if (path.startsWith(prefix + sub) && path.length() > prefix.length()) {
                result.put(path.substring(prefix.length()), bytes);
            }
        });
        return result;
    }
}
