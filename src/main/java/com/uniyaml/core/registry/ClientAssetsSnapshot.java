package com.uniyaml.core.registry;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** 客户端资源清单（{@code client.json}）：纹理、模型、声音 id。 */
public final class ClientAssetsSnapshot {

    public static final ClientAssetsSnapshot INSTANCE = new ClientAssetsSnapshot();

    private volatile Set<String> textures = Set.of();
    private volatile Set<String> models = Set.of();
    private volatile Set<String> sounds = Set.of();
    private volatile long loadedMtime = -1;
    private volatile boolean loaded;

    private ClientAssetsSnapshot() {
    }

    public boolean loaded() {
        return loaded;
    }

    public Set<String> textures() {
        return textures;
    }

    public Set<String> models() {
        return models;
    }

    public Set<String> sounds() {
        return sounds;
    }

    public boolean hasTexture(String id) {
        return textures.contains(id);
    }

    public boolean hasModel(String id) {
        return models.contains(id);
    }

    public synchronized void load(Path file) {
        if (file == null || !Files.isRegularFile(file)) {
            return;
        }
        try {
            long mtime = Files.getLastModifiedTime(file).toMillis();
            if (mtime == loadedMtime) {
                return;
            }
            Object parsed = com.uniyaml.core.contract.ContractValidator.read(
                    Files.readString(file, StandardCharsets.UTF_8));
            if (!(parsed instanceof Map<?, ?> root)) {
                return;
            }
            textures = readSet(root.get("textures"));
            models = readSet(root.get("models"));
            sounds = readSet(root.get("sounds"));
            loadedMtime = mtime;
            loaded = true;
        } catch (Exception ignored) {
            // 没有客户端清单就退回不校验
        }
    }

    public void restore(Set<String> textures, Set<String> models, Set<String> sounds) {
        this.textures = Set.copyOf(textures);
        this.models = Set.copyOf(models);
        this.sounds = Set.copyOf(sounds);
        this.loaded = true;
    }

    private static Set<String> readSet(Object value) {
        Set<String> result = new TreeSet<>();
        if (value instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof String text) {
                    result.add(text);
                }
            }
        }
        return result;
    }
}
