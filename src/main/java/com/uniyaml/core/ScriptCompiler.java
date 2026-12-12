package com.uniyaml.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/** Compiles parsed scripts into instructions and diagnostics. */
public final class ScriptCompiler {

    private final DirectiveRegistry registry;

    public ScriptCompiler(DirectiveRegistry registry) {
        this.registry = registry;
    }

    private com.uniyaml.core.template.TemplateStore templates;

    public ScriptCompiler withTemplates(com.uniyaml.core.template.TemplateStore templates) {
        this.templates = templates;
        return this;
    }

    public CompiledScript compile(SourceFile source) {
        List<Diagnostic> diagnostics = new ArrayList<>();
        ScriptResolver.Resolved read = ScriptResolver.resolve(source);
        diagnostics.addAll(read.diagnostics());

        if (read.root() == null) {
            return new CompiledScript(source, List.of(), List.copyOf(diagnostics));
        }

        if (!(read.root() instanceof YamlMap root)) {
            diagnostics.add(Diagnostic.error("UY007", read.root().span(),
                            "脚本根节点必须是映射（key: value），实际是" + describe(read.root()))
                    .withHint("例如：\nlog:\n  - \"hello\""));
            return new CompiledScript(source, List.of(), List.copyOf(diagnostics));
        }

        if (templates != null) {
            root = (YamlMap) templates.expand(root, diagnostics);
        }

        root = com.uniyaml.core.generate.GeneratorExpander.expand(root, registry, diagnostics);
        root = (YamlMap) VariableExpander.expandSkippingRuntimeTemplates(
                root, read.variables(), diagnostics);

        List<Instruction> instructions = new ArrayList<>();

        for (YamlEntry entry : root.entries()) {
            if (isDefinition(entry.key())) {
                continue;
            }

            Optional<Directive> found = registry.get(entry.key());
            if (found.isEmpty()) {
                diagnostics.add(unknownDirective(entry));
                continue;
            }

            Directive directive = found.get();
            Validated validated;
            if (directive.kind() == ValueKind.MAP) {
                if (entry.value() instanceof YamlMap map) {
                    validated = validateMapping(directive, entry.keySpan(), "", map, diagnostics);
                } else {
                    typeMismatch(ValueKind.MAP, "", entry.value(), diagnostics);
                    validated = Validated.invalid();
                }
            } else {
                validated = validateKind(directive.kind(), List.of(), "", entry.value(), diagnostics);
            }

            if (validated.ok()) {
                instructions.add(new Instruction(directive.id(), validated.value(), entry.value().span()));
            }
        }

        // Phase mixing: startup-only directives and reloadable ones in one file means
        // the user will edit items and expect a reload to apply them.
        boolean hasStartup = instructions.stream()
                .anyMatch(instruction -> Phase.of(instruction.directive()) == Phase.STARTUP);
        boolean hasReloadable = instructions.stream()
                .anyMatch(instruction -> Phase.of(instruction.directive()) != Phase.STARTUP);
        if (hasStartup && hasReloadable) {
            diagnostics.add(Diagnostic.warning("UY063", root.span(),
                            "同一个文件里混了启动期指令（items / blocks / worldgen）和可重载指令")
                    .withHint("把启动期指令放到 scripts/startup/，其余放到 scripts/server/；"
                            + "启动期指令改完需要重启游戏才会生效"));
        }

        return new CompiledScript(source, List.copyOf(instructions), List.copyOf(diagnostics));

    }


    private static boolean isDefinition(String key) {
        return key.startsWith("_") || key.startsWith("x-");
    }

    private Diagnostic unknownDirective(YamlEntry entry) {
        StringBuilder hint = new StringBuilder("可用指令: ").append(String.join(", ", registry.ids()));
        Optional<String> suggestion = Suggestions.closest(entry.key(), registry.ids());
        if (suggestion.isPresent()) {
            hint.insert(0, "你是不是想写 `" + suggestion.get() + "`？\n");
        }
        return Diagnostic.error("UY001", entry.keySpan(), "未知指令 `" + entry.key() + "`")
                .withHint(hint.toString());
    }

    private Validated validateMapping(Directive directive, SourceSpan anchor, String context, YamlMap node,
                                      List<Diagnostic> diagnostics) {
        boolean ok = true;
        Map<String, Object> result = new LinkedHashMap<>();
        Set<String> seen = new LinkedHashSet<>();

        for (YamlEntry entry : node.entries()) {
            seen.add(entry.key());
            Optional<FieldSpec> spec = directive.fields().stream()
                    .filter(field -> field.name().equals(entry.key()))
                    .findFirst();

            if (spec.isEmpty()) {
                ok = false;
                diagnostics.add(unknownField(directive, entry));
                continue;
            }

            FieldSpec field = spec.get();
            Validated validated = validateKind(field.kind(), field.enumValues(),
                    "字段 `" + entry.key() + "` ", entry.value(), diagnostics);
            if (validated.ok()) {
                result.put(entry.key(), validated.value());
            } else {
                ok = false;
            }
        }

        for (FieldSpec field : directive.fields()) {
            if (field.required() && !seen.contains(field.name())) {
                ok = false;
                diagnostics.add(Diagnostic.error("UY003", anchor,
                                context + "指令 `" + directive.id() + "` 缺少必填字段 `" + field.name() + "`")
                        .withHint("必填字段: " + requiredNames(directive)));
            }
        }

        return new Validated(ok, result);
    }

    private Diagnostic unknownField(Directive directive, YamlEntry entry) {
        StringBuilder hint = new StringBuilder("可用字段: ")
                .append(directive.fields().stream().map(FieldSpec::name).collect(Collectors.joining(", ")));
        Optional<String> suggestion = Suggestions.closest(entry.key(), directive.fieldNames());
        if (suggestion.isPresent()) {
            hint.insert(0, "你是不是想写 `" + suggestion.get() + "`？\n");
        }
        return Diagnostic.error("UY002", entry.keySpan(),
                "指令 `" + directive.id() + "` 没有字段 `" + entry.key() + "`").withHint(hint.toString());
    }

    private static String requiredNames(Directive directive) {
        return directive.fields().stream()
                .filter(FieldSpec::required)
                .map(FieldSpec::name)
                .collect(Collectors.joining(", "));
    }


    private Validated validateKind(ValueKind kind, List<String> enumValues, String context,
                                   YamlNode node, List<Diagnostic> diagnostics) {
        return switch (kind) {
            case STRING -> expectString(context, node, diagnostics);
            case STRING_OR_STRING_LIST -> expectStringOrStringList(context, node, diagnostics);
            case INT -> expectNumber(true, context, node, diagnostics);
            case FLOAT -> expectNumber(false, context, node, diagnostics);
            case BOOL -> expectBoolean(context, node, diagnostics);
            case ENUM -> expectEnum(enumValues, context, node, diagnostics);
            case LIST -> expectList(context, node, diagnostics);
            case MAP -> node instanceof YamlMap map
                    ? new Validated(true, toPlain(map))
                    : fail(typeMismatch(ValueKind.MAP, context, node, diagnostics));
            case RECIPES -> node instanceof YamlMap map
                    ? new Validated(true, com.uniyaml.core.recipe.RecipeValidator.validate(map, diagnostics))
                    : fail(typeMismatch(ValueKind.RECIPES, context, node, diagnostics));
            case DATAPACK -> node instanceof YamlMap map
                    ? new Validated(true, DatapackValidator.validate(map, diagnostics))
                    : fail(typeMismatch(ValueKind.DATAPACK, context, node, diagnostics));
            case ITEMS -> node instanceof YamlMap map
                    ? new Validated(true, com.uniyaml.core.content.ContentCollector.collectItems(map, diagnostics))
                    : fail(typeMismatch(ValueKind.ITEMS, context, node, diagnostics));
            case BLOCKS -> node instanceof YamlMap map
                    ? new Validated(true, com.uniyaml.core.content.ContentCollector.collectBlocks(map, diagnostics))
                    : fail(typeMismatch(ValueKind.BLOCKS, context, node, diagnostics));
            case EVENT -> {
                if (!(node instanceof YamlMap) && !(node instanceof YamlSeq)) {
                    yield fail(typeMismatch(ValueKind.EVENT, context, node, diagnostics));
                }
                yield new Validated(true, com.uniyaml.core.event.EventCompiler.compileAll(node, diagnostics));
            }
            case RECIPE_FILTERS -> node instanceof YamlSeq seq
                    ? new Validated(true, com.uniyaml.core.recipe.RecipeFilterParser.parse(seq, diagnostics))
                    : fail(typeMismatch(ValueKind.RECIPE_FILTERS, context, node, diagnostics));
            case ASSERT -> new Validated(true, com.uniyaml.core.assertion.Assertion.parse(node, diagnostics));
            case GENERATE -> fail(Diagnostic.error("UY055", node.span(),
                    "`generate` 应在展开阶段处理（内部错误）"));
            case PATCHES -> new Validated(true, com.uniyaml.core.patch.RecipePatch.parse(node, diagnostics));
            case TAGS -> node instanceof YamlMap map
                    ? new Validated(true, com.uniyaml.core.tags.TagCollector.parse(map, diagnostics))
                    : fail(typeMismatch(ValueKind.TAGS, context, node, diagnostics));
            case ADVANCEMENT -> node instanceof YamlMap map
                    ? new Validated(true, com.uniyaml.core.advancement.AdvancementCompiler
                            .compile(map, diagnostics))
                    : fail(typeMismatch(ValueKind.ADVANCEMENT, context, node, diagnostics));
            case LOOT -> node instanceof YamlMap map
                    ? new Validated(true, com.uniyaml.core.loot.LootCompiler.compile(map, diagnostics))
                    : fail(typeMismatch(ValueKind.LOOT, context, node, diagnostics));
            case WORLDGEN -> node instanceof YamlMap map
                    ? new Validated(true, com.uniyaml.core.worldgen.WorldgenCompiler.compile(map, diagnostics))
                    : fail(typeMismatch(ValueKind.WORLDGEN, context, node, diagnostics));
            case STRUCTURES -> node instanceof YamlMap map
                    ? new Validated(true, com.uniyaml.core.structure.StructureCollector.collect(map, diagnostics))
                    : fail(typeMismatch(ValueKind.STRUCTURES, context, node, diagnostics));
            case ITEM_PATCHES -> node instanceof YamlMap map
                    ? new Validated(true, com.uniyaml.core.content.ItemPatchCollector.collect(map, diagnostics))
                    : fail(typeMismatch(ValueKind.ITEM_PATCHES, context, node, diagnostics));
            case BLOCK_PATCHES -> node instanceof YamlMap blockMap
                    ? new Validated(true, com.uniyaml.core.content.BlockPatchCollector.collect(blockMap, diagnostics))
                    : fail(typeMismatch(ValueKind.BLOCK_PATCHES, context, node, diagnostics));
            case ENTITY_ATTRIBUTES -> node instanceof YamlMap entityMap
                    ? new Validated(true, com.uniyaml.core.content.EntityAttributeCollector.collect(entityMap, diagnostics))
                    : fail(typeMismatch(ValueKind.ENTITY_ATTRIBUTES, context, node, diagnostics));
            case STRUCTURE_PATCHES -> {
                if (!(node instanceof YamlSeq seq)) {
                    yield fail(typeMismatch(ValueKind.STRUCTURE_PATCHES, context, node, diagnostics));
                }
                List<YamlMap> patches = new ArrayList<>();
                for (YamlNode item : seq.items()) {
                    if (item instanceof YamlMap patch) {
                        patches.add(patch);
                    } else {
                        diagnostics.add(Diagnostic.error("UY004", item.span(),
                                com.uniyaml.core.Docs.fmt(
                                        "`structures_patch` 的每一项都必须是映射（至少含 id）",
                                        "Every `structures_patch` item must be a mapping with an `id`")));
                    }
                }
                yield new Validated(true, patches);
            }
            case TOPOLOGY -> node instanceof YamlMap map
                    ? new Validated(true, com.uniyaml.core.topology.TopologyParser.parse(map, diagnostics))
                    : fail(typeMismatch(ValueKind.TOPOLOGY, context, node, diagnostics));
            case ANY -> new Validated(true, toPlain(node));
        };
    }

    private Validated expectString(String context, YamlNode node, List<Diagnostic> diagnostics) {
        if (node instanceof YamlScalar scalar && scalar.value() instanceof String text) {
            return new Validated(true, text);
        }
        return fail(typeMismatch(ValueKind.STRING, context, node, diagnostics));
    }

    private Validated expectStringOrStringList(String context, YamlNode node, List<Diagnostic> diagnostics) {
        if (node instanceof YamlScalar scalar && scalar.value() instanceof String text) {
            return new Validated(true, text);
        }
        if (node instanceof YamlSeq seq) {
            List<String> items = new ArrayList<>(seq.items().size());
            boolean ok = true;
            for (YamlNode item : seq.items()) {
                if (item instanceof YamlScalar scalar && scalar.value() instanceof String text) {
                    items.add(text);
                } else {
                    diagnostics.add(typeMismatch(ValueKind.STRING, "列表项", item, diagnostics));
                    ok = false;
                }
            }
            return new Validated(ok, List.copyOf(items));
        }
        return fail(typeMismatch(ValueKind.STRING_OR_STRING_LIST, context, node, diagnostics));
    }

    private Validated expectNumber(boolean integerOnly, String context, YamlNode node,
                                   List<Diagnostic> diagnostics) {
        if (node instanceof YamlScalar scalar && scalar.value() instanceof Number number) {
            boolean integral = number instanceof Integer || number instanceof Long
                    || number instanceof Short || number instanceof Byte;
            if (!integerOnly || integral) {
                return new Validated(true, number);
            }
            diagnostics.add(Diagnostic.error("UY004", node.span(),
                            context + "期望整数，实际是" + describe(node))
                    .withHint("去掉小数点，或把该字段定义改成小数类型"));
            return Validated.invalid();
        }
        return fail(typeMismatch(integerOnly ? ValueKind.INT : ValueKind.FLOAT, context, node, diagnostics));
    }

    private Validated expectBoolean(String context, YamlNode node, List<Diagnostic> diagnostics) {
        if (node instanceof YamlScalar scalar && scalar.value() instanceof Boolean value) {
            return new Validated(true, value);
        }
        return fail(typeMismatch(ValueKind.BOOL, context, node, diagnostics));
    }

    private Validated expectEnum(List<String> allowed, String context, YamlNode node,
                                 List<Diagnostic> diagnostics) {
        if (node instanceof YamlScalar scalar && scalar.value() instanceof String text) {
            if (allowed.contains(text)) {
                return new Validated(true, text);
            }
            Diagnostic diagnostic = Diagnostic.error("UY006", node.span(),
                    context + "取值 `" + text + "` 不合法").withHint("可选: " + String.join(", ", allowed));
            Optional<String> suggestion = Suggestions.closest(text, allowed);
            if (suggestion.isPresent()) {
                diagnostics.add(diagnostic.withHint(
                        "你是不是想写 `" + suggestion.get() + "`？\n可选: " + String.join(", ", allowed)));
            } else {
                diagnostics.add(diagnostic);
            }
            return Validated.invalid();
        }
        return fail(typeMismatch(ValueKind.ENUM, context, node, diagnostics));
    }

    private Validated expectList(String context, YamlNode node, List<Diagnostic> diagnostics) {
        if (node instanceof YamlSeq seq) {
            return new Validated(true, seq.items().stream().map(ScriptCompiler::toPlain).toList());
        }
        return fail(typeMismatch(ValueKind.LIST, context, node, diagnostics));
    }

    private Diagnostic typeMismatch(ValueKind expected, String context, YamlNode node,
                                    List<Diagnostic> diagnostics) {
        Diagnostic diagnostic = Diagnostic.error("UY004", node.span(),
                context + "期望" + expected.label() + "，实际是" + describe(node));

        if (node instanceof YamlScalar scalar && expected == ValueKind.STRING
                && (scalar.value() instanceof Number || scalar.value() instanceof Boolean)) {
            diagnostic = diagnostic.withHint("没加引号的值会被 YAML 解析成数字/布尔；要当字符串用就加引号，例如 \"123\"");
        }
        diagnostics.add(diagnostic);
        return diagnostic;
    }


    private static Validated fail(Diagnostic ignored) {
        return Validated.invalid();
    }

    private record Validated(boolean ok, Object value) {
        static Validated invalid() {
            return new Validated(false, null);
        }
    }

    private static Object toPlain(YamlNode node) {
        return switch (node) {
            case YamlScalar scalar -> scalar.value();
            case YamlSeq seq -> seq.items().stream().map(ScriptCompiler::toPlain).toList();
            case YamlMap map -> {
                Map<String, Object> result = new LinkedHashMap<>();
                for (YamlEntry entry : map.entries()) {
                    result.put(entry.key(), toPlain(entry.value()));
                }
                yield result;
            }
            case YamlInclude include -> Map.of("!include", include.target());
        };
    }

    private static String describe(YamlNode node) {
        return switch (node) {
            case YamlScalar scalar -> switch (scalar.value()) {
                case null -> "空值";
                case String text -> "字符串 `" + text + "`";
                case Integer number -> "整数 " + number;
                case Long number -> "整数 " + number;
                case Double number -> "小数 " + number;
                case Boolean value -> "布尔值 " + value;
                default -> scalar.value().getClass().getSimpleName() + " `" + scalar.value() + "`";
            };
            case YamlSeq seq -> "列表（" + seq.items().size() + " 项）";
            case YamlMap map -> "映射（" + map.entries().size() + " 个键）";
            case YamlInclude include -> "include `" + include.target() + "`";
        };
    }
}
