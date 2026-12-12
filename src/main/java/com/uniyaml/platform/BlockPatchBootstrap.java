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
import com.uniyaml.core.content.BlockPatch;

/** Reads {@code blocks_patch:} from the scripts once, at startup. */
public final class BlockPatchBootstrap {

    private static volatile List<BlockPatch> cached;

    private BlockPatchBootstrap() {
    }

    public static synchronized List<BlockPatch> load(Path scriptsDir) {
        if (cached == null) {
            cached = read(scriptsDir);
        }
        return cached;
    }

    public static synchronized void invalidate() {
        cached = null;
    }

    static List<BlockPatch> read(Path scriptsDir) {
        List<BlockPatch> patches = new ArrayList<>();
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
            UniYamlCommon.LOGGER.warn("UniYAML: 读取方块补丁失败: {}", e.toString());
            return patches;
        }

        ScriptCompiler compiler = new ScriptCompiler(DirectiveRegistry.builtin());
        for (Path file : files) {
            CompiledScript compiled;
            try {
                compiled = compiler.compile(SourceFile.read(file));
            } catch (Exception e) {
                continue;
            }
            for (Instruction instruction : compiled.instructions()) {
                if (!"blocks_patch".equals(instruction.directive())
                        || !(instruction.value() instanceof List<?> list)) {
                    continue;
                }
                for (Object value : list) {
                    if (value instanceof BlockPatch patch) {
                        patches.add(patch);
                    }
                }
            }
            for (Diagnostic diagnostic : compiled.diagnostics()) {
                if (diagnostic.isError()) {
                    UniYamlCommon.LOGGER.error("UniYAML: 方块补丁 {} 编译错误 {} {}", file.getFileName(),
                            diagnostic.code(), diagnostic.message());
                }
            }
        }
        return patches;
    }

}
