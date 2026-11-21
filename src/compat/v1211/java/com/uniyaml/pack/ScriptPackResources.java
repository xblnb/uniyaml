package com.uniyaml.pack;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.Set;

import com.uniyaml.core.ScriptData;
import com.uniyaml.core.pack.PackIndex;
import com.uniyaml.core.pack.PackMeta;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.metadata.MetadataSectionSerializer;
import net.minecraft.server.packs.metadata.pack.PackMetadataSection;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.util.InclusiveRange;

/**
 * 把 {@link ScriptData} 暴露成 Minecraft 的 {@link PackResources}。
 *
 * <p>这里只做一层薄壳：路径解析、命名空间划分、列表语义都在
 * {@link PackIndex} 里，可以脱离游戏测试。</p>
 */
public final class ScriptPackResources implements PackResources {

    private final PackLocationInfo location;
    private final PackType type;

    /** 惰性索引：脚本在服务端启动后才生成内容，构造时快照会导致首批资源读不到。 */
    private volatile PackIndex index;
    private volatile int indexVersion = -1;

    /** 版本无关的构造入口：各加载器的注入点只调它，构造参数的差异留在本文件里。 */
    public static ScriptPackResources create(PackType type) {
        return new ScriptPackResources(new PackLocationInfo(
                "uniyaml_scripts", Component.literal("UniYAML scripts"),
                PackSource.BUILT_IN, Optional.empty()), type);
    }

    public ScriptPackResources(PackLocationInfo location, PackType type) {
        this.location = location;
        this.type = type;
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
            // 格式号与 supported_formats 都是版本相关的：1.21.1 数据 48 / 资源 34，
            // 1.20.1 两者都是 15，且没有 supported_formats。
            var version = com.uniyaml.core.McVersion.current();
            return (T) new PackMetadataSection(
                    Component.literal("UniYAML scripts"),
                    version.dataPackFormat(),
                    version.supportsSupportedFormats()
                            ? Optional.of(new InclusiveRange<>(
                                    version.resourcePackFormat(), version.dataPackFormat()))
                            : Optional.empty());
        }
        return null;
    }

    @Override
    public PackLocationInfo location() {
        return location;
    }

    @Override
    public void close() {
        // 内容全在内存里，无需释放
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
