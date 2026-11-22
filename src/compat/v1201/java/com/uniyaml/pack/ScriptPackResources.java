package com.uniyaml.pack;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Set;

import com.uniyaml.core.ScriptData;
import com.uniyaml.core.pack.PackIndex;
import com.uniyaml.core.pack.PackMeta;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.metadata.MetadataSectionSerializer;
import net.minecraft.server.packs.metadata.pack.PackMetadataSection;
import net.minecraft.server.packs.resources.IoSupplier;

/** PackResources adapter exposing generated content to the game. */
public final class ScriptPackResources implements PackResources {

    private static final String NAME = "uniyaml_scripts";

    private final PackType type;

    private volatile PackIndex index;
    private volatile int indexVersion = -1;

    public ScriptPackResources(PackType type) {
        this.type = type;
    }

    public static ScriptPackResources create(PackType type) {
        return new ScriptPackResources(type);
    }

    private PackIndex index() {
        ScriptData data = ScriptData.INSTANCE;
        int current = data.version();
        PackIndex snapshot = index;
        if (snapshot == null || indexVersion != current) {
            snapshot = PackIndex.of(data.paths());
            index = snapshot;
            indexVersion = current;
        }
        return snapshot;
    }

    @Override
    public IoSupplier<InputStream> getRootResource(String... path) {
        if (path.length == 1 && PACK_META.equals(path[0])) {
            byte[] meta = metaJson().getBytes(StandardCharsets.UTF_8);
            return () -> new ByteArrayInputStream(meta);
        }
        return null;
    }

    @Override
    public IoSupplier<InputStream> getResource(PackType packType, ResourceLocation resource) {
        byte[] bytes = index().resource(kind(packType), resource.getNamespace(), resource.getPath());
        return bytes == null ? null : () -> new ByteArrayInputStream(bytes);
    }

    @Override
    public void listResources(PackType packType, String namespace, String directory, ResourceOutput output) {
        index().list(kind(packType), namespace, directory).forEach((path, bytes) -> output.accept(
                com.uniyaml.compat.Ids.of(namespace, path),
                () -> new ByteArrayInputStream(bytes)));
    }

    @Override
    public Set<String> getNamespaces(PackType packType) {
        return index().namespaces(kind(packType));
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> T getMetadataSection(MetadataSectionSerializer<T> serializer) {
        if (serializer == PackMetadataSection.TYPE) {
            // 1.20.1 PackMetadataSection takes only (description, format).
            return (T) new PackMetadataSection(
                    Component.literal("UniYAML scripts"),
                    com.uniyaml.core.McVersion.current().dataPackFormat());
        }
        return null;
    }

    @Override
    public String packId() {
        return NAME;
    }

    @Override
    public void close() {
        // Everything lives in memory; nothing to close.
    }

    private String metaJson() {
        return type == PackType.CLIENT_RESOURCES
                ? PackMeta.resourceJson("UniYAML scripts")
                : PackMeta.json("UniYAML scripts");
    }

    private static PackIndex.Kind kind(PackType type) {
        return type == PackType.CLIENT_RESOURCES ? PackIndex.Kind.RESOURCES : PackIndex.Kind.DATA;
    }
}
