package com.uniyaml.platform;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import com.uniyaml.UniYamlCommon;
import com.uniyaml.core.CompiledScript;
import com.uniyaml.core.Diagnostic;
import com.uniyaml.core.DirectiveRegistry;
import com.uniyaml.core.Instruction;
import com.uniyaml.core.ScriptCompiler;
import com.uniyaml.core.SourceFile;
import com.uniyaml.core.content.ItemPatch;
import com.uniyaml.core.content.ItemPatchCollector;

/**
 * Reads {@code items_patch:} from the scripts at startup.
 *
 * <p>Data components are attached to items before the server exists, so the patches cannot wait for
 * a resource reload; this runs once, during mod construction / the component event, and caches the
 * result for the rest of the session.
 */
public final class ItemPatchBootstrap {

    private static volatile List<ItemPatch> cached;
    private static volatile boolean warnedUnsupported;

    private ItemPatchBootstrap() {
    }

    public static synchronized List<ItemPatch> load(Path scriptsDir) {
        if (cached == null) {
            cached = read(scriptsDir);
        }
        return cached;
    }

    public static synchronized void invalidate() {
        cached = null;
    }

    static List<ItemPatch> read(Path scriptsDir) {
        List<ItemPatch> patches = new ArrayList<>();
        if (scriptsDir == null || !Files.isDirectory(scriptsDir)) {
            return patches;
        }
        List<Path> files;
        try (Stream<Path> walk = Files.walk(scriptsDir)) {
            files = walk.filter(Files::isRegularFile)
                    .filter(path -> {
                        String name = path.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
                        return name.endsWith(".yaml") || name.endsWith(".yml");
                    })
                    .sorted(Comparator.comparing(Path::toString))
                    .toList();
        } catch (Exception e) {
            UniYamlCommon.LOGGER.warn("UniYAML: 读取物品补丁失败: {}", e.toString());
            return patches;
        }

        ScriptCompiler compiler = new ScriptCompiler(DirectiveRegistry.builtin());
        for (Path file : files) {
            List<Diagnostic> diagnostics = new ArrayList<>();
            CompiledScript compiled;
            try {
                compiled = compiler.compile(SourceFile.read(file));
            } catch (Exception e) {
                continue;
            }
            diagnostics.addAll(compiled.diagnostics());
            for (Instruction instruction : compiled.instructions()) {
                if (!"items_patch".equals(instruction.directive())
                        || !(instruction.value() instanceof java.util.Map<?, ?> map)) {
                    continue;
                }
                for (Object value : map.values()) {
                    if (value instanceof ItemPatch patch) {
                        patches.add(patch);
                    }
                }
            }
            for (Diagnostic diagnostic : diagnostics) {
                if (diagnostic.isError()) {
                    UniYamlCommon.LOGGER.error("UniYAML: 物品补丁 {} 编译错误 {} {}", file.getFileName(),
                            diagnostic.code(), diagnostic.message());
                }
            }
        }
        if (!patches.isEmpty() && !supported() && !warnedUnsupported) {
            warnedUnsupported = true;
            UniYamlCommon.LOGGER.warn("UniYAML: items_patch 只在 NeoForge 上生效（当前加载器为 {}），已跳过 {} 条",
                    loaderId(), patches.size());
        }
        return patches;
    }

    private static boolean supported() {
        return "neoforge".equals(loaderId());
    }

    private static String loaderId() {
        try {
            return Platforms.get().loaderId();
        } catch (Throwable ignored) {
            return "unknown";
        }
    }
}
