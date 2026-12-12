package com.uniyaml.platform;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import com.uniyaml.UniYamlCommon;
import com.uniyaml.core.CompiledScript;
import com.uniyaml.core.DirectiveRegistry;
import com.uniyaml.core.Instruction;
import com.uniyaml.core.ScriptCompiler;
import com.uniyaml.core.SourceFile;
import com.uniyaml.core.content.EntityAttributePatch;

/** Reads {@code entity_attributes:} from the scripts once, at startup. */
public final class EntityAttributeBootstrap {

    private static volatile List<EntityAttributePatch> cached;

    private EntityAttributeBootstrap() {
    }

    public static synchronized List<EntityAttributePatch> load(Path scriptsDir) {
        if (cached == null) {
            cached = read(scriptsDir);
        }
        return cached;
    }

    public static synchronized void invalidate() {
        cached = null;
    }

    static List<EntityAttributePatch> read(Path scriptsDir) {
        List<EntityAttributePatch> patches = new ArrayList<>();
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
                if (!"entity_attributes".equals(instruction.directive())
                        || !(instruction.value() instanceof List<?> list)) {
                    continue;
                }
                for (Object value : list) {
                    if (value instanceof EntityAttributePatch patch) {
                        patches.add(patch);
                    }
                }
            }
            compiled.diagnostics().stream().filter(d -> d.isError())
                    .forEach(d -> UniYamlCommon.LOGGER.error(
                            "UniYAML: 实体属性 {} 编译错误 {} {}", file.getFileName(),
                            d.code(), d.message()));
        }
        return patches;
    }
}
