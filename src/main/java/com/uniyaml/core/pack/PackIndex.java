package com.uniyaml.core.pack;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * 脚本产物的只读索引：资源路径 -> 字节。
 *
 * <p>刻意做成纯 Java：Minecraft 的 {@code PackResources} 只是一层很薄的壳，
 * 路径解析、命名空间划分、列表语义这些容易出错的部分全部能离线测。</p>
 */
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

    /** 从「资源路径 -> JSON 文本」构建。 */
    public static PackIndex of(Map<String, String> contents) {
        Map<String, byte[]> files = new LinkedHashMap<>();
        contents.forEach((path, text) -> files.put(path, text.getBytes(StandardCharsets.UTF_8)));
        return new PackIndex(files);
    }

    public int size() {
        return files.size();
    }

    /** 根目录文件（如 {@code pack.mcmeta}），即既不在 data/ 也不在 assets/ 下的条目。 */
    public Map<String, byte[]> rootFiles() {
        Map<String, byte[]> result = new LinkedHashMap<>();
        files.forEach((path, bytes) -> {
            if (!path.startsWith("data/") && !path.startsWith("assets/")) {
                result.put(path, bytes);
            }
        });
        return result;
    }

    /** 某个包类型下所有命名空间。 */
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

    /**
     * 查询单个资源。
     *
     * @param path 相对命名空间的路径，例如 {@code recipe/ruby_block.json}
     */
    public byte[] resource(Kind kind, String namespace, String path) {
        return files.get(kind.directory() + "/" + namespace + "/" + path);
    }

    /**
     * 列出某目录下的资源。
     *
     * <p>返回的键是<b>相对命名空间根</b>的路径（包含目录），例如
     * {@code tags/item/gems.json}——这正是 {@code PackResources.ResourceOutput}
     * 要求的形态：原版 {@code FilePackResources} 也是这么做的，
     * {@code FileToIdConverter} 会自己剥掉目录前缀。</p>
     *
     * @param directory 相对命名空间的目录，空串表示全部；例如 {@code recipe}、{@code tags/item}
     * @return 相对命名空间根的路径 -> 内容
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
