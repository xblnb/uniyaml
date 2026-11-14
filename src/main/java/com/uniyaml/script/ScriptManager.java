package com.uniyaml.script;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

import com.mojang.logging.LogUtils;
import net.minecraft.server.MinecraftServer;
import net.neoforged.fml.loading.FMLPaths;
import org.slf4j.Logger;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Comparator;
import java.util.Set;
import java.util.stream.Stream;

/**
 * 脚本目录的扫描、解析与分发。
 *
 * <p>脚本放在 {@code config/uniyaml/scripts} 下，每个文件是一个 YAML 映射，
 * 键为「指令」id，值为该指令的参数：</p>
 *
 * <pre>
 * log:
 *   - "UniYAML 已加载"
 * </pre>
 *
 * <p>新增能力 = 往 {@link #register(ScriptHandler)} 注册一个 handler，无需改动解析逻辑。</p>
 */
public final class ScriptManager {

    public static final ScriptManager INSTANCE = new ScriptManager();

    /** 相对 {@code FMLPaths.CONFIGDIR} 的脚本目录。 */
    private static final String SCRIPT_DIR = "uniyaml/scripts";

    private static final Logger LOGGER = LogUtils.getLogger();

    private final Map<String, ScriptHandler> handlers = new LinkedHashMap<>();
    private final List<ScriptFile> scripts = new ArrayList<>();

    private ScriptManager() {
        register(new com.uniyaml.script.handlers.LogHandler());
    }

    public void register(ScriptHandler handler) {
        ScriptHandler previous = handlers.put(handler.id(), handler);
        if (previous != null) {
            LOGGER.warn("脚本指令 '{}' 被重复注册，后者覆盖前者", handler.id());
        }
    }

    public Path scriptsDir() {
        return FMLPaths.CONFIGDIR.get().resolve(SCRIPT_DIR);
    }

    public List<ScriptFile> scripts() {
        return List.copyOf(scripts);
    }

    /** 已注册的指令 id，用于错误提示与 {@code /uniyaml status} 展示。 */
    public Set<String> directiveIds() {
        return Collections.unmodifiableSet(new LinkedHashSet<>(handlers.keySet()));
    }

    /**
     * 重新扫描并执行全部脚本。允许重复调用（{@code /uniyaml reload}）。
     *
     * <p>单个文件/指令出错不会中断整体加载，错误会收集起来返回给调用方。</p>
     */
    public ReloadResult reload(MinecraftServer server) {
        scripts.clear();

        List<ScriptError> errors = new ArrayList<>();
        Path dir = scriptsDir();

        try {
            Files.createDirectories(dir);
        } catch (IOException e) {
            errors.add(new ScriptError(dir, "<init>", "无法创建脚本目录: " + e.getMessage()));
            return new ReloadResult(errors);
        }

        writeExampleIfMissing(dir);

        List<Path> files;
        try (Stream<Path> walk = Files.walk(dir)) {
            files = walk
                    .filter(Files::isRegularFile)
                    .filter(ScriptManager::isYaml)
                    .sorted(Comparator.comparing(Path::toString))
                    .toList();
        } catch (IOException e) {
            errors.add(new ScriptError(dir, "<scan>", "无法遍历脚本目录: " + e.getMessage()));
            return new ReloadResult(errors);
        }

        ScriptContext context = new ScriptContext(server);

        for (Path file : files) {
            Map<String, Object> root;
            try {
                root = parse(file);
            } catch (Exception e) {
                errors.add(new ScriptError(file, "<parse>", describe(e)));
                continue;
            }

            scripts.add(new ScriptFile(file, root));

            for (Map.Entry<String, Object> entry : root.entrySet()) {
                String directive = entry.getKey();
                ScriptHandler handler = handlers.get(directive);
                if (handler == null) {
                    errors.add(new ScriptError(file, directive, "未知指令，可用: " + String.join(", ", handlers.keySet())));
                    continue;
                }
                try {
                    handler.run(context, file, entry.getValue());
                } catch (Exception e) {
                    errors.add(new ScriptError(file, directive, describe(e)));
                }
            }
        }

        LOGGER.info("UniYAML: 已加载 {} 个脚本文件，{} 条错误", scripts.size(), errors.size());
        for (ScriptError error : errors) {
            LOGGER.error("UniYAML: {} [{}] {}", error.file().getFileName(), error.directive(), error.message());
        }

        return new ReloadResult(errors);
    }

    /** 首次运行时放一个可执行示例，方便确认脚本目录确实生效。 */
    private static void writeExampleIfMissing(Path dir) {
        Path example = dir.resolve("example.yaml");
        if (Files.exists(example)) {
            return;
        }
        String content = """
                # UniYAML 示例脚本
                # 修改后执行 /uniyaml reload 生效；日志里会打印 [UniYAML/example.yaml]
                log:
                  - "UniYAML 示例脚本已执行"
                """;
        try {
            Files.writeString(example, content, StandardCharsets.UTF_8);
        } catch (IOException e) {
            LOGGER.warn("UniYAML: 无法写入示例脚本 {}", example, e);
        }
    }

    private static Map<String, Object> parse(Path file) throws IOException {        LoaderOptions options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        Yaml yaml = new Yaml(new SafeConstructor(options));

        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            Object root = yaml.load(reader);
            if (root == null) {
                return Map.of();
            }
            if (!(root instanceof Map<?, ?> map)) {
                throw new IllegalArgumentException("脚本根节点必须是映射（key: value），实际为 " + root.getClass().getSimpleName());
            }
            Map<String, Object> result = new LinkedHashMap<>();
            map.forEach((key, value) -> result.put(String.valueOf(key), value));
            return result;
        }
    }

    private static boolean isYaml(Path path) {
        String name = path.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
        return name.endsWith(".yaml") || name.endsWith(".yml");
    }

    private static String describe(Throwable error) {
        String message = error.getMessage();
        return message == null ? error.getClass().getSimpleName() : message;
    }

    /** 一次 reload 的结果。 */
    public record ReloadResult(List<ScriptError> errors) {
        public boolean ok() {
            return errors.isEmpty();
        }
    }
}
