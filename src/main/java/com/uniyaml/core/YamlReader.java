package com.uniyaml.core;

import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.representer.Representer;
import org.yaml.snakeyaml.error.Mark;
import org.yaml.snakeyaml.error.MarkedYAMLException;
import org.yaml.snakeyaml.error.YAMLException;
import org.yaml.snakeyaml.nodes.MappingNode;
import org.yaml.snakeyaml.nodes.Node;
import org.yaml.snakeyaml.nodes.NodeTuple;
import org.yaml.snakeyaml.nodes.ScalarNode;
import org.yaml.snakeyaml.nodes.SequenceNode;
import org.yaml.snakeyaml.nodes.Tag;

/**
 * YAML -> {@link YamlNode}，保留行列、检测重复键。
 *
 * <p>用 {@code compose()} 而不是 {@code load()}：前者给出节点树和 Mark，
 * 后者直接给 Java 对象，位置信息全部丢失。</p>
 */
public final class YamlReader {

    private YamlReader() {
    }

    /** 读取结果：成功时 root 非空；致命语法错误时 root 为 null，错误在 diagnostics 里。 */
    public record ReadResult(YamlNode root, List<Diagnostic> diagnostics) {
    }

    public static ReadResult read(SourceFile source) {
        List<Diagnostic> diagnostics = new ArrayList<>();
        Node root;

        try (Reader reader = new StringReader(source.text())) {
            LoaderOptions options = new LoaderOptions();
            DumperOptions dumper = new DumperOptions();
            root = new Yaml(new SafeConstructor(options), new Representer(dumper), dumper,
                    options, new Yaml12Resolver()).compose(reader);
        } catch (MarkedYAMLException e) {
            diagnostics.add(Diagnostic.error("UY005", spanOf(source, e), problemText(e)));
            return new ReadResult(null, diagnostics);
        } catch (YAMLException | IOException e) {
            diagnostics.add(Diagnostic.error("UY005",
                    SourceSpan.point(source.path(), 1, 1),
                    "无法解析 YAML: " + e.getMessage()));
            return new ReadResult(null, diagnostics);
        }

        if (root == null) {
            return new ReadResult(new YamlMap(List.of(), SourceSpan.point(source.path(), 1, 1)), diagnostics);
        }

        ScalarConstructor constructor = new ScalarConstructor(new LoaderOptions());
        YamlNode node = convert(source.path(), root, constructor, diagnostics);
        return new ReadResult(node, diagnostics);
    }

    private static YamlNode convert(Path file, Node node, ScalarConstructor constructor,
                                    List<Diagnostic> diagnostics) {
        SourceSpan span = spanOf(file, node);

        if (node instanceof MappingNode mapping) {
            List<YamlEntry> entries = new ArrayList<>();
            List<YamlNode> merges = new ArrayList<>();
            Set<String> seen = new HashSet<>();

            for (NodeTuple tuple : mapping.getValue()) {
                String key = keyText(tuple.getKeyNode());
                YamlNode value = convert(file, tuple.getValueNode(), constructor, diagnostics);

                // YAML 合并键：<<: *anchor / <<: [*a, *b]
                if (key.equals("<<")) {
                    merges.add(value);
                    continue;
                }

                if (!seen.add(key)) {
                    diagnostics.add(Diagnostic.error("UY008", spanOf(file, tuple.getKeyNode()),
                                    "重复的键 `" + key + "`")
                            .withHint("同一个脚本文件里同一指令只能出现一次，可以把其中一条移到另一个文件"));
                    continue;
                }
                entries.add(new YamlEntry(key, spanOf(file, tuple.getKeyNode()), value));
            }

            if (merges.isEmpty()) {
                return new YamlMap(List.copyOf(entries), span);
            }

            // 显式写的键优先，合并进来的只补缺
            Set<String> present = new HashSet<>();
            entries.forEach(entry -> present.add(entry.key()));

            List<YamlEntry> merged = new ArrayList<>();
            for (YamlNode merge : merges) {
                collectMerge(merge, present, merged, diagnostics);
            }
            merged.addAll(entries);
            return new YamlMap(List.copyOf(merged), span);
        }

        if (node instanceof SequenceNode sequence) {
            List<YamlNode> items = new ArrayList<>();
            for (Node item : sequence.getValue()) {
                items.add(convert(file, item, constructor, diagnostics));
            }
            return new YamlSeq(List.copyOf(items), span);
        }

        if (node instanceof ScalarNode scalar) {
            if ("!include".equals(scalar.getTag().getValue())) {
                return new YamlInclude(scalar.getValue().trim(), span);
            }
            Object value;
            try {
                value = constructor.constructScalarValue(scalar);
            } catch (YAMLException e) {
                value = scalar.getValue();
            }
            return new YamlScalar(value, span);
        }

        throw new IllegalStateException("未支持的 YAML 节点类型: " + node.getClass().getName());
    }

    /** 展开合并键：映射直接合并，映射列表按顺序合并（先出现的优先）。 */
    private static void collectMerge(YamlNode merge, Set<String> present,
                                     List<YamlEntry> out, List<Diagnostic> diagnostics) {
        if (merge instanceof YamlMap map) {
            for (YamlEntry entry : map.entries()) {
                if (present.add(entry.key())) {
                    out.add(entry);
                }
            }
            return;
        }
        if (merge instanceof YamlSeq seq) {
            for (YamlNode item : seq.items()) {
                collectMerge(item, present, out, diagnostics);
            }
            return;
        }
        diagnostics.add(Diagnostic.error("UY027", merge.span(),
                "合并键 `<<` 的值必须是映射或映射列表，实际是" + nodeKind(merge)));
    }

    private static String nodeKind(YamlNode node) {
        if (node instanceof YamlScalar) {
            return "标量";
        }
        if (node instanceof YamlSeq) {
            return "列表";
        }
        if (node instanceof YamlMap) {
            return "映射";
        }
        return "未知节点";
    }

    private static String keyText(Node keyNode) {
        if (keyNode instanceof ScalarNode scalar) {
            return scalar.getValue();
        }
        return "<复杂键>";
    }

    private static SourceSpan spanOf(Path file, Node node) {
        return spanOf(file, node.getStartMark(), node.getEndMark());
    }

    private static SourceSpan spanOf(SourceFile source, MarkedYAMLException e) {
        Mark mark = e.getProblemMark();
        if (mark == null) {
            return SourceSpan.point(source.path(), 1, 1);
        }
        return SourceSpan.point(source.path(), mark.getLine() + 1, mark.getColumn() + 1);
    }

    private static SourceSpan spanOf(Path file, Mark start, Mark end) {
        if (start == null) {
            return SourceSpan.point(file, 1, 1);
        }
        int startLine = start.getLine() + 1;
        int startColumn = start.getColumn() + 1;
        if (end == null) {
            return SourceSpan.point(file, startLine, startColumn);
        }
        int endLine = Math.max(end.getLine() + 1, startLine);
        int endColumn = end.getColumn() + 1;
        return new SourceSpan(file, startLine, startColumn, endLine, endColumn);
    }

    private static String problemText(MarkedYAMLException e) {        String context = e.getContext();
        String problem = e.getProblem();
        if (context != null && problem != null) {
            return context + ": " + problem;
        }
        if (problem != null) {
            return problem;
        }
        return "YAML 语法错误";
    }

    /**
     * SnakeYAML 2.x 把 {@code construct} 收成了 protected 的 {@code constructObject}，
     * 这里继承出来，只用于给标量做隐式类型解析（"200" -> Integer，"true" -> Boolean）。
     */
    private static final class ScalarConstructor extends SafeConstructor {

        ScalarConstructor(LoaderOptions options) {
            super(options);
        }

        Object constructScalarValue(Node node) {
            // SnakeYAML 的 ConstructYamlInt 只认 0x/0b/0 前缀，不认 YAML 1.2 的 0o，
            // 而且会把 012 当八进制；这里按 1.2 core 自己解析整数。
            if (node instanceof ScalarNode scalar && Tag.INT.equals(scalar.getTag())) {
                String text = scalar.getValue().replace("_", "");
                try {
                    boolean negative = text.startsWith("-");
                    String body = text.startsWith("-") || text.startsWith("+")
                            ? text.substring(1) : text;
                    int radix = 10;
                    if (body.startsWith("0o")) {
                        radix = 8;
                        body = body.substring(2);
                    } else if (body.startsWith("0x")) {
                        radix = 16;
                        body = body.substring(2);
                    }
                    if (!body.isEmpty()) {
                        java.math.BigInteger value = new java.math.BigInteger(body, radix);
                        if (negative) {
                            value = value.negate();
                        }
                        if (value.bitLength() < 32) {
                            return value.intValue();
                        }
                        if (value.bitLength() < 64) {
                            return value.longValue();
                        }
                        return value;
                    }
                } catch (NumberFormatException ignored) {
                    // 交给 SnakeYAML 兜底
                }
            }
            return constructObject(node);
        }
    }
}
