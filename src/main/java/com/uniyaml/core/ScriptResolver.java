package com.uniyaml.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 脚本预处理：{@code !include}、{@code extends:}、{@code vars:}。
 *
 * <ul>
 *   <li>{@code !include 相对路径}：递归展开；相对当前文件，支持 .yaml/.yml 省略；</li>
 *   <li>{@code extends: base.yaml}：先加载基线，再把当前文件深层合并上去；</li>
 *   <li>{@code vars:}：当前文件的变量作用域，向 include 继承；</li>
 *   <li>变量插值在 include 展开前完成，避免父文件二次插值 include 的内容。</li>
 * </ul>
 */
public final class ScriptResolver {

    private static final int MAX_DEPTH = 32;

    public record Resolved(YamlNode root, Map<String, Object> variables,
                            List<Diagnostic> diagnostics) {
    }

    private record Loaded(YamlNode root, Map<String, Object> scope) {
    }

    private static final class Context {
        final List<Path> stack = new ArrayList<>();
        final List<Diagnostic> diagnostics = new ArrayList<>();
        int depth;
    }

    private ScriptResolver() {
    }

    public static Resolved resolve(SourceFile source) {
        Context context = new Context();
        Loaded loaded = load(source.path(), source.text(), Map.of(), context, null);
        return new Resolved(loaded.root(), loaded.scope(), context.diagnostics);
    }

    private static Loaded load(Path file, String text, Map<String, Object> inherited,
                               Context context, SourceSpan where) {
        Path absolute = file == null ? Path.of(".") : file.toAbsolutePath().normalize();
        if (context.stack.contains(absolute)) {
            context.diagnostics.add(Diagnostic.error("UY111", where,
                    "循环引用：`" + absolute + "` 已经在 include/extends 链上"));
            return new Loaded(new YamlMap(List.of(), where), inherited);
        }
        if (context.depth >= MAX_DEPTH) {
            context.diagnostics.add(Diagnostic.error("UY112", where,
                    "include/extends 嵌套超过 " + MAX_DEPTH + " 层"));
            return new Loaded(new YamlMap(List.of(), where), inherited);
        }
        context.depth++;
        context.stack.add(absolute);
        try {
            YamlReader.ReadResult read = YamlReader.read(new SourceFile(absolute, text));
            context.diagnostics.addAll(read.diagnostics());
            YamlNode root = read.root();
            if (root == null) {
                return new Loaded(new YamlMap(List.of(), SourceSpan.point(absolute, 1, 1)),
                        inherited);
            }
            Map<String, Object> parent = new LinkedHashMap<>(inherited);
            parent.put("file", absolute.getFileName() == null ? "" : absolute.getFileName().toString());
            parent.put("dir", absolute.getParent() == null ? "" : absolute.getParent().toString());
            parent.put("env", System.getenv());

            Map<String, Object> scope = new LinkedHashMap<>(parent);
            if (root instanceof YamlMap map) {
                YamlEntry vars = map.entry("vars").orElse(null);
                if (vars != null) {
                    if (vars.value() instanceof YamlMap varsMap) {
                        for (YamlEntry entry : varsMap.entries()) {
                            YamlNode value = VariableExpander.expandSkippingGenerate(
                                    entry.value(), scope, context.diagnostics);
                            scope.put(entry.key(), toObject(value));
                        }
                    } else {
                        context.diagnostics.add(Diagnostic.error("UY116", vars.value().span(),
                                "`vars` 必须是映射"));
                    }
                }
            }

            // 先做本文件插值，再展开 include；被 include 的内容不会二次插值
            root = VariableExpander.expandSkippingRuntimeTemplates(root, scope, context.diagnostics);
            root = substituteIncludes(root, absolute, scope, context);
            root = applyExtends(root, absolute, parent, context);
            root = stripControlKeys(root);
            return new Loaded(root, scope);
        } finally {
            context.stack.remove(context.stack.size() - 1);
            context.depth--;
        }
    }

    private static YamlNode substituteIncludes(YamlNode node, Path file,
                                               Map<String, Object> scope, Context context) {
        if (node instanceof YamlInclude include) {
            String target = VariableExpander.interpolateText(include.target(), scope,
                    include.span(), context.diagnostics);
            Path resolved = resolveFile(file, target);
            if (resolved == null) {
                context.diagnostics.add(Diagnostic.error("UY110", include.span(),
                                "include 文件不存在：`" + target + "`")
                        .withHint("路径相对当前文件；可以省略 .yaml/.yml"));
                return new YamlMap(List.of(), include.span());
            }
            String text;
            try {
                text = Files.readString(resolved, StandardCharsets.UTF_8);
            } catch (IOException e) {
                context.diagnostics.add(Diagnostic.error("UY110", include.span(),
                        "读取 include 文件失败：`" + resolved + "`（" + e.getMessage() + "）"));
                return new YamlMap(List.of(), include.span());
            }
            return load(resolved, text, scope, context, include.span()).root();
        }
        if (node instanceof YamlMap map) {
            List<YamlEntry> entries = new ArrayList<>(map.entries().size());
            for (YamlEntry entry : map.entries()) {
                entries.add(new YamlEntry(entry.key(), entry.keySpan(),
                        substituteIncludes(entry.value(), file, scope, context)));
            }
            return new YamlMap(List.copyOf(entries), map.span());
        }
        if (node instanceof YamlSeq seq) {
            List<YamlNode> items = new ArrayList<>(seq.items().size());
            for (YamlNode item : seq.items()) {
                items.add(substituteIncludes(item, file, scope, context));
            }
            return new YamlSeq(List.copyOf(items), seq.span());
        }
        return node;
    }

    private static YamlNode applyExtends(YamlNode root, Path file,
                                         Map<String, Object> inherited, Context context) {
        if (!(root instanceof YamlMap map)) {
            return root;
        }
        YamlEntry extendsEntry = map.entry("extends").orElse(null);
        if (extendsEntry == null) {
            return root;
        }
        List<String> bases = new ArrayList<>();
        if (extendsEntry.value() instanceof YamlScalar scalar
                && scalar.value() instanceof String value) {
            bases.add(value);
        } else if (extendsEntry.value() instanceof YamlSeq seq) {
            for (YamlNode item : seq.items()) {
                if (item instanceof YamlScalar scalar && scalar.value() instanceof String value) {
                    bases.add(value);
                } else {
                    context.diagnostics.add(Diagnostic.error("UY115", item.span(),
                            "`extends` 的每一项都应是文件路径"));
                }
            }
        } else {
            context.diagnostics.add(Diagnostic.error("UY115", extendsEntry.value().span(),
                    "`extends` 应是路径或路径列表"));
            return root;
        }

        YamlNode merged = new YamlMap(List.of(), root.span());
        for (String base : bases) {
            Path resolved = resolveFile(file, base);
            if (resolved == null) {
                context.diagnostics.add(Diagnostic.error("UY110", extendsEntry.keySpan(),
                                "extends 基线不存在：`" + base + "`")
                        .withHint("路径相对当前文件；可以省略 .yaml/.yml"));
                continue;
            }
            String text;
            try {
                text = Files.readString(resolved, StandardCharsets.UTF_8);
            } catch (IOException e) {
                context.diagnostics.add(Diagnostic.error("UY110", extendsEntry.keySpan(),
                        "读取 extends 基线失败：`" + resolved + "`（" + e.getMessage() + "）"));
                continue;
            }
            if (context.stack.contains(resolved.toAbsolutePath().normalize())) {
                context.diagnostics.add(Diagnostic.error("UY114", extendsEntry.keySpan(),
                        "extends 循环引用：`" + resolved + "`"));
                continue;
            }
            YamlNode baseRoot = load(resolved, text, inherited, context,
                    extendsEntry.keySpan()).root();
            merged = deepMerge(merged, baseRoot);
        }

        List<YamlEntry> overrides = new ArrayList<>();
        for (YamlEntry entry : map.entries()) {
            if (!entry.key().equals("extends") && !entry.key().equals("vars")) {
                overrides.add(entry);
            }
        }
        return deepMerge(merged, new YamlMap(List.copyOf(overrides), map.span()));
    }

    /** 同键都是映射就递归；列表/标量由后者覆盖。 */
    private static YamlNode deepMerge(YamlNode base, YamlNode override) {
        if (base instanceof YamlMap baseMap && override instanceof YamlMap overrideMap) {
            Map<String, YamlEntry> byKey = new LinkedHashMap<>();
            for (YamlEntry entry : baseMap.entries()) {
                byKey.put(entry.key(), entry);
            }
            for (YamlEntry entry : overrideMap.entries()) {
                YamlEntry previous = byKey.get(entry.key());
                byKey.put(entry.key(), previous == null ? entry : new YamlEntry(entry.key(),
                        entry.keySpan(), deepMerge(previous.value(), entry.value())));
            }
            return new YamlMap(List.copyOf(byKey.values()), overrideMap.span());
        }
        return override;
    }

    private static YamlNode stripControlKeys(YamlNode root) {
        if (!(root instanceof YamlMap map)) {
            return root;
        }
        List<YamlEntry> entries = new ArrayList<>();
        for (YamlEntry entry : map.entries()) {
            if (!entry.key().equals("vars") && !entry.key().equals("extends")) {
                entries.add(entry);
            }
        }
        return new YamlMap(List.copyOf(entries), map.span());
    }

    private static Path resolveFile(Path from, String target) {
        if (target == null || target.isBlank()) {
            return null;
        }
        Path path = Path.of(target);
        Path base = from == null || from.getParent() == null
                ? Path.of(".").toAbsolutePath() : from.getParent();
        Path candidate = path.isAbsolute() ? path : base.resolve(path);
        candidate = candidate.normalize();
        if (Files.isRegularFile(candidate)) {
            return candidate;
        }
        if (!target.contains(".")) {
            for (String suffix : List.of(".yaml", ".yml")) {
                Path withSuffix = Path.of(candidate + suffix);
                if (Files.isRegularFile(withSuffix)) {
                    return withSuffix;
                }
            }
        }
        return null;
    }

    private static Object toObject(YamlNode node) {
        if (node instanceof YamlScalar scalar) {
            return scalar.value();
        }
        if (node instanceof YamlSeq seq) {
            List<Object> items = new ArrayList<>();
            for (YamlNode item : seq.items()) {
                items.add(toObject(item));
            }
            return items;
        }
        if (node instanceof YamlMap map) {
            Map<String, Object> result = new LinkedHashMap<>();
            for (YamlEntry entry : map.entries()) {
                result.put(entry.key(), toObject(entry.value()));
            }
            return result;
        }
        return null;
    }
}
