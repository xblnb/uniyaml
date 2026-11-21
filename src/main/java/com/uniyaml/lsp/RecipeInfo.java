package com.uniyaml.lsp;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.uniyaml.core.Diagnostic;
import com.uniyaml.core.Severity;
import com.uniyaml.core.SourceFile;
import com.uniyaml.core.SourceSpan;
import com.uniyaml.core.YamlEntry;
import com.uniyaml.core.YamlMap;
import com.uniyaml.core.YamlNode;
import com.uniyaml.core.YamlReader;
import com.uniyaml.core.YamlScalar;
import com.uniyaml.core.contract.ContractLibrary;
import com.uniyaml.core.recipe.RecipeField;
import com.uniyaml.core.recipe.RecipeSchemas;
import com.uniyaml.core.recipe.RecipeType;
import com.uniyaml.core.topology.TopologyBaseline;

/**
 * 配方声明上的轻量信息：Hover 卡片 + 蓝色 Information 波浪线。
 *
 * <p>信息只回答“这是什么、有哪些字段、必填什么、例子在哪”，
 * 不在这里重复诊断，也不展开整张契约。</p>
 */
public final class RecipeInfo {

    public static final String CODE = "UY200";

    private static final Map<String, String> DISPLAY = Map.of(
            "create:crushing", com.uniyaml.lsp.L10n.tr("Create 粉碎", "Create crushing"),
            "create:milling", com.uniyaml.lsp.L10n.tr("Create 研磨", "Create milling"),
            "create:pressing", com.uniyaml.lsp.L10n.tr("Create 压板", "Create pressing"),
            "create:mixing", com.uniyaml.lsp.L10n.tr("Create 混合", "Create mixing"),
            "minecraft:crafting_shapeless", com.uniyaml.lsp.L10n.tr("原版无序合成", "Vanilla shapeless"),
            "minecraft:crafting_shaped", com.uniyaml.lsp.L10n.tr("原版有序合成", "Vanilla shaped"),
            "minecraft:smelting", com.uniyaml.lsp.L10n.tr("原版熔炼", "Vanilla smelting"));

    private RecipeInfo() {
    }

    /** 光标在配方 key 上时返回 Hover；不抢 type/字段的 Hover。 */
    public static Object hover(LspFeatures.Doc doc, int line, int character) {
        if (doc == null) {
            return null;
        }
        YamlMap recipes = recipes(doc);
        if (recipes == null) {
            return null;
        }
        for (YamlEntry entry : recipes.entries()) {
            if (!contains(entry.keySpan(), line, character)) {
                continue;
            }
            String type = typeOf(entry);
            if (type == null) {
                return null;
            }
            String markdown = card(type);
            if (markdown == null) {
                return null;
            }
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("contents", Map.of("kind", "markdown", "value", markdown));
            result.put("range", range(entry.keySpan()));
            return result;
        }
        return null;
    }

    /** 每个已知配方的 key 上生成一条 Information 诊断，形成蓝色波浪线。 */
    public static List<Diagnostic> diagnostics(SourceFile source) {
        List<Diagnostic> result = new ArrayList<>();
        YamlMap recipes = recipes(source);
        if (recipes == null) {
            return result;
        }
        for (YamlEntry entry : recipes.entries()) {
            String type = typeOf(entry);
            if (type == null) {
                continue;
            }
            Meta meta = meta(type);
            if (meta == null || meta.fields().isEmpty()) {
                continue;
            }
            String message = "`" + type + "` · " + meta.display()
                    + " · " + meta.fields().size() + com.uniyaml.lsp.L10n.tr(" 字段", " fields");
            result.add(new Diagnostic(CODE, Severity.INFO, entry.keySpan(), message, null));
        }
        return result;
    }

    private static String card(String type) {
        Meta meta = meta(type);
        if (meta == null) {
            return null;
        }
        StringBuilder text = new StringBuilder();
        text.append("**").append(type).append("**");
        if (!meta.display().isBlank()) {
            text.append(" · ").append(meta.display());
        }
        if (!meta.fields().isEmpty()) {
            text.append(com.uniyaml.lsp.L10n.tr("\n\n字段 `", "\n\nFields: `")).append(String.join(", ", meta.fields())).append('`');
        }
        if (!meta.required().isEmpty()) {
            text.append(com.uniyaml.lsp.L10n.tr("\n\n必填 `", "\n\nRequired: `")).append(String.join(", ", meta.required())).append('`');
        }
        String example = example(type);
        if (example != null) {
            text.append(com.uniyaml.lsp.L10n.tr("\n\n示例 `", "\n\nExample: `")).append(example).append('`');
        }
        return text.toString();
    }

    private static Meta meta(String type) {
        RecipeType builtin = RecipeSchemas.get(type);
        if (builtin.known()) {
            List<String> fields = builtin.fieldNames();
            List<String> required = builtin.fields().stream()
                    .filter(RecipeField::required).map(RecipeField::name).toList();
            return new Meta(DISPLAY.getOrDefault(type, ""), fields, required);
        }
        var contract = ContractLibrary.INSTANCE.get(type);
        if (contract.isPresent()) {
            List<String> fields = contract.get().fieldNames();
            List<String> required = contract.get().fields().stream()
                    .filter(ContractLibrary.Field::required).map(ContractLibrary.Field::name).toList();
            return new Meta(DISPLAY.getOrDefault(type, ""), fields, required);
        }
        return null;
    }

    private static String example(String type) {
        for (var entry : TopologyBaseline.INSTANCE.entries()) {
            if (type.equals(entry.type())) {
                return entry.id();
            }
        }
        return null;
    }

    private static String typeOf(YamlEntry entry) {
        if (!(entry.value() instanceof YamlMap body)) {
            return null;
        }
        YamlNode type = body.entry("type").map(YamlEntry::value).orElse(null);
        if (type instanceof YamlScalar scalar && scalar.value() instanceof String text) {
            return text;
        }
        return null;
    }

    private static YamlMap recipes(LspFeatures.Doc doc) {
        return recipes(new SourceFile(doc.path(), doc.text()));
    }

    private static YamlMap recipes(SourceFile source) {
        try {
            YamlNode root = YamlReader.read(source).root();
            if (!(root instanceof YamlMap map)) {
                return null;
            }
            YamlNode recipes = map.entry("recipes").map(YamlEntry::value).orElse(null);
            return recipes instanceof YamlMap entries ? entries : null;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static boolean contains(SourceSpan span, int line, int character) {
        if (span == null) {
            return false;
        }
        int startLine = span.startLine() - 1;
        int endLine = span.endLine() - 1;
        if (line < startLine || line > endLine) {
            return false;
        }
        if (line == startLine && character < span.startColumn() - 1) {
            return false;
        }
        return line != endLine || character <= span.endColumn() - 1;
    }

    private static Map<String, Object> range(SourceSpan span) {
        Map<String, Object> start = new LinkedHashMap<>();
        start.put("line", Math.max(0, span.startLine() - 1));
        start.put("character", Math.max(0, span.startColumn() - 1));
        Map<String, Object> end = new LinkedHashMap<>();
        end.put("line", Math.max(0, span.endLine() - 1));
        end.put("character", Math.max(0, span.endColumn() - 1));
        Map<String, Object> range = new LinkedHashMap<>();
        range.put("start", start);
        range.put("end", end);
        return range;
    }

    private record Meta(String display, List<String> fields, List<String> required) {
    }
}
