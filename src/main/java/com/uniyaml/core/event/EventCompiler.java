package com.uniyaml.core.event;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.uniyaml.core.Diagnostic;
import com.uniyaml.core.FieldSpec;
import com.uniyaml.core.Suggestions;
import com.uniyaml.core.ValueKind;
import com.uniyaml.core.YamlEntry;
import com.uniyaml.core.YamlMap;
import com.uniyaml.core.YamlNode;
import com.uniyaml.core.YamlScalar;
import com.uniyaml.core.YamlSeq;

/**
 * {@code on:} 指令的编译：事件名、条件表达式、动作列表全部在这里校验。
 *
 * <pre>
 * on:
 *   event: player.logged_in
 *   when:
 *     - player.health &lt; 10
 *   do:
 *     - message: "&amp;c血量告急"
 *     - give: {item: minecraft:bread, count: 3}
 * </pre>
 */
public final class EventCompiler {

    private static final Set<String> FIELDS = Set.of("event", "when", "do");

    private EventCompiler() {
    }

    /**
     * 编译 {@code on:} 的值：可以是单个绑定映射，也可以是绑定列表。
     *
     * <p>列表形式是为了让一个文件里写多个事件——顶层键同一文件只能出现一次。</p>
     */
    public static List<EventBinding> compileAll(YamlNode node, List<Diagnostic> diagnostics) {
        if (node instanceof YamlMap map) {
            return compile(map, diagnostics).map(List::of).orElseGet(List::of);
        }
        if (node instanceof YamlSeq seq) {
            List<EventBinding> bindings = new ArrayList<>();
            for (YamlNode item : seq.items()) {
                if (!(item instanceof YamlMap map)) {
                    diagnostics.add(Diagnostic.error("UY004", item.span(),
                            "事件绑定必须是映射（event/when/do），实际是" + kindOf(item)));
                    continue;
                }
                compile(map, diagnostics).ifPresent(bindings::add);
            }
            return List.copyOf(bindings);
        }
        diagnostics.add(Diagnostic.error("UY004", node.span(),
                "`on` 期望映射或映射列表，实际是" + kindOf(node)));
        return List.of();
    }

    public static Optional<EventBinding> compile(YamlMap node, List<Diagnostic> diagnostics) {
        boolean ok = true;

        for (YamlEntry entry : node.entries()) {
            if (!FIELDS.contains(entry.key())) {
                ok = false;
                diagnostics.add(Diagnostic.error("UY002", entry.keySpan(),
                                "`on` 没有字段 `" + entry.key() + "`")
                        .withHint("可用字段: event, when, do"));
            }
        }

        // ---- event
        YamlEntry eventEntry = node.entry("event").orElse(null);
        if (eventEntry == null) {
            diagnostics.add(Diagnostic.error("UY003", node.span(), "`on` 缺少必填字段 `event`")
                    .withHint("例如 event: player.logged_in"));
            return Optional.empty();
        }

        String eventId = null;
        if (eventEntry.value() instanceof YamlScalar scalar && scalar.value() instanceof String text) {
            eventId = text;
        } else {
            diagnostics.add(Diagnostic.error("UY004", eventEntry.value().span(),
                    "`event` 期望字符串，例如 player.logged_in"));
            return Optional.empty();
        }

        Optional<EventSpec> found = EventRegistry.get(eventId);
        if (found.isEmpty()) {
            String hint = Suggestions.closest(eventId, EventRegistry.ids())
                    .map(name -> "你是不是想写 `" + name + "`？\n")
                    .orElse("");
            diagnostics.add(Diagnostic.error("UY030", eventEntry.value().span(),
                            "未知事件 `" + eventId + "`")
                    .withHint(hint + "可用事件: " + String.join(", ", EventRegistry.ids())));
            return Optional.empty();
        }
        EventSpec spec = found.get();

        // ---- when
        List<EventBinding.Condition> conditions = new ArrayList<>();
        YamlEntry whenEntry = node.entry("when").orElse(null);
        if (whenEntry != null) {
            if (!(whenEntry.value() instanceof YamlSeq seq)) {
                diagnostics.add(Diagnostic.error("UY004", whenEntry.value().span(),
                        "`when` 期望列表，每一项是一个条件表达式"));
                ok = false;
            } else {
                for (YamlNode item : seq.items()) {
                    Optional<EventBinding.Condition> condition = condition(item, spec, diagnostics);
                    if (condition.isPresent()) {
                        conditions.add(condition.get());
                    } else {
                        ok = false;
                    }
                }
            }
        }

        // ---- do
        List<EventBinding.ActionCall> actions = new ArrayList<>();
        YamlEntry doEntry = node.entry("do").orElse(null);
        if (doEntry == null) {
            diagnostics.add(Diagnostic.error("UY003", node.span(), "`on` 缺少必填字段 `do`")
                    .withHint("例如 do: [ {message: \"hello\"} ]"));
            ok = false;
        } else if (!(doEntry.value() instanceof YamlSeq seq)) {
            diagnostics.add(Diagnostic.error("UY004", doEntry.value().span(),
                    "`do` 期望列表，每一项是一个动作"));
            ok = false;
        } else if (seq.items().isEmpty()) {
            diagnostics.add(Diagnostic.error("UY003", doEntry.value().span(),
                    "`do` 不能为空，至少要有一个动作"));
            ok = false;
        } else {
            for (YamlNode item : seq.items()) {
                Optional<EventBinding.ActionCall> action = action(item, spec, diagnostics);
                if (action.isPresent()) {
                    actions.add(action.get());
                    if (action.get().id().equals("cancel") && !spec.cancellable()) {
                        diagnostics.add(Diagnostic.warning("UY036", action.get().span(),
                                "事件 `" + eventId + "` 不可取消，`cancel` 不会生效"));
                    }
                } else {
                    ok = false;
                }
            }
        }

        return ok
                ? Optional.of(new EventBinding(eventId, List.copyOf(conditions), List.copyOf(actions), node.span()))
                : Optional.empty();
    }

    // ---------------------------------------------------------------- 条件

    private static Optional<EventBinding.Condition> condition(YamlNode node, EventSpec spec, List<Diagnostic> diagnostics) {
        if (!(node instanceof YamlScalar scalar) || !(scalar.value() instanceof String text)) {
            diagnostics.add(Diagnostic.error("UY004", node.span(),
                    "条件必须是字符串表达式，例如 \"player.health < 10\""));
            return Optional.empty();
        }

        Expr expr;
        try {
            expr = ExprParser.parse(text);
        } catch (ExprParser.ExprException e) {
            diagnostics.add(ExprParser.diagnostic(e, text, node.span()));
            return Optional.empty();
        }

        ExprType type = ExprChecker.infer(expr, spec.propertyMap(), diagnostics, node.span());
        if (type == null) {
            return Optional.empty();
        }
        if (type != ExprType.BOOLEAN) {
            diagnostics.add(Diagnostic.error("UY033", node.span(),
                            "条件必须是布尔值，实际是" + type.label())
                    .withHint("例如 \"player.health < 10\" 或 \"block.id == \\\"minecraft:stone\\\"\""));
            return Optional.empty();
        }
        return Optional.of(new EventBinding.Condition(expr, text));
    }

    // ---------------------------------------------------------------- 动作

    private static Optional<EventBinding.ActionCall> action(YamlNode node, EventSpec eventSpec, List<Diagnostic> diagnostics) {
        // 无参动作可以写成裸名字：- cancel
        if (node instanceof YamlScalar scalar && scalar.value() instanceof String name) {
            ActionSpec spec = ActionRegistry.get(name).orElse(null);
            if (spec == null) {
                diagnostics.add(unknownAction(name, node.span()));
                return Optional.empty();
            }
            if (!spec.fields().isEmpty()) {
                diagnostics.add(Diagnostic.error("UY034", node.span(),
                                "动作 `" + name + "` 需要参数，写成 `" + name + ": {...}`")
                        .withHint("可用字段: " + String.join(", ", spec.fieldNames())));
                return Optional.empty();
            }
            return Optional.of(new EventBinding.ActionCall(name, Map.of(), node.span()));
        }

        if (!(node instanceof YamlMap map)) {
            diagnostics.add(Diagnostic.error("UY034", node.span(),
                    "动作必须写成 `动作名: 参数`，实际是" + kindOf(node)));
            return Optional.empty();
        }

        if (map.entries().size() != 1) {
            diagnostics.add(Diagnostic.error("UY034", map.span(),
                            "一个动作映射里只能有一个动作，实际有 " + map.entries().size() + " 个")
                    .withHint("把它们拆成列表里的多项：do: [ {a: ...}, {b: ...} ]"));
            return Optional.empty();
        }

        YamlEntry entry = map.entries().get(0);
        String name = entry.key();
        ActionSpec spec = ActionRegistry.get(name).orElse(null);
        if (spec == null) {
            diagnostics.add(unknownAction(name, entry.keySpan()));
            return Optional.empty();
        }

        YamlNode value = entry.value();

        // 单字段动作支持简写：- message: "hello"
        if (!(value instanceof YamlMap) && spec.fields().size() == 1) {
            FieldSpec only = spec.fields().values().iterator().next();
            Optional<Object> converted = convert(only, value, "动作 `" + name + "` 的", diagnostics);
            if (converted.isEmpty()) {
                return Optional.empty();
            }
            Object convertedValue = converted.get();
            if (convertedValue instanceof String template
                    && (name.equals("message") || name.equals("title") || name.equals("log"))
                    && !validateTemplate(template, eventSpec, entry.keySpan(), diagnostics)) {
                return Optional.empty();
            }
            return Optional.of(new EventBinding.ActionCall(
                    name, Map.of(only.name(), convertedValue), entry.keySpan()));
        }

        if (!(value instanceof YamlMap fields)) {
            diagnostics.add(Diagnostic.error("UY034", value.span(),
                            "动作 `" + name + "` 需要参数映射")
                    .withHint("可用字段: " + String.join(", ", spec.fieldNames())));
            return Optional.empty();
        }

        boolean ok = true;
        Map<String, Object> values = new LinkedHashMap<>();
        Set<String> seen = new LinkedHashSet<>();

        for (YamlEntry field : fields.entries()) {
            seen.add(field.key());
            FieldSpec fieldSpec = spec.fields().get(field.key());
            if (fieldSpec == null) {
                ok = false;
                diagnostics.add(Diagnostic.error("UY002", field.keySpan(),
                                "动作 `" + name + "` 没有字段 `" + field.key() + "`")
                        .withHint("可用字段: " + String.join(", ", spec.fieldNames())));
                continue;
            }
            Optional<Object> converted = convert(fieldSpec, field.value(),
                    "动作 `" + name + "` 的", diagnostics);
            if (converted.isPresent()) {
                values.put(field.key(), converted.get());
            } else {
                ok = false;
            }
        }

        for (FieldSpec fieldSpec : spec.fields().values()) {
            if (fieldSpec.required() && !seen.contains(fieldSpec.name())) {
                ok = false;
                diagnostics.add(Diagnostic.error("UY003", fields.span(),
                        "动作 `" + name + "` 缺少必填字段 `" + fieldSpec.name() + "`"));
            }
        }

        if (ok && values.get("name") instanceof String varName
                && (name.equals("set_var") || name.equals("add_var") || name.equals("log_var")
                        || name.equals("set_pvar") || name.equals("add_pvar") || name.equals("log_pvar"))
                && !varName.matches("[a-z0-9_]+")) {
            ok = false;
            diagnostics.add(Diagnostic.error("UY034", entry.keySpan(),
                            "变量名 `" + varName + "` 不合法")
                    .withHint("只能用小写字母、数字、下划线，例如 heals"));
        }

        if (ok && (name.equals("message") || name.equals("title") || name.equals("log"))) {
            for (String field : List.of("text", "subtitle")) {
                if (values.get(field) instanceof String template) {
                    ok = validateTemplate(template, eventSpec, entry.keySpan(), diagnostics) && ok;
                }
            }
        }

        return ok ? Optional.of(new EventBinding.ActionCall(name, values, entry.keySpan())) : Optional.empty();
    }

    /** vars.<name> 或 pvar.<name>。 */
    private static boolean isVariablePath(String path) {
        for (String prefix : List.of("vars.", "pvar.")) {
            if (path.startsWith(prefix) && path.length() > prefix.length()
                    && path.substring(prefix.length()).matches("[a-z0-9_]+")) {
                return true;
            }
        }
        return false;
    }

    /** 模板里的每个 ${路径} 都必须是事件属性或变量。 */
    private static boolean validateTemplate(String template, EventSpec spec, com.uniyaml.core.SourceSpan span,
                                            List<Diagnostic> diagnostics) {
        boolean ok = true;
        for (String path : Templates.paths(template)) {
            boolean known = spec.properties().stream().anyMatch(property -> property.name().equals(path))
                    || isVariablePath(path);
            if (!known) {
                ok = false;
                List<String> available = spec.properties().stream()
                        .map(PropertySpec::name).sorted().toList();
                diagnostics.add(Diagnostic.error("UY037", span,
                                "模板里的 `${" + path + "}` 不是这个事件的属性")
                        .withHint("可用属性: " + String.join(", ", available) + "；变量用 ${vars.<name>}"));
            }
        }
        return ok;
    }

    private static Diagnostic unknownAction(String name, com.uniyaml.core.SourceSpan span) {
        String hint = Suggestions.closest(name, ActionRegistry.ids())
                .map(closest -> "你是不是想写 `" + closest + "`？\n")
                .orElse("");
        return Diagnostic.error("UY035", span, "未知动作 `" + name + "`")
                .withHint(hint + "可用动作: " + String.join(", ", ActionRegistry.ids()));
    }

    // ---------------------------------------------------------------- 字段值

    private static Optional<Object> convert(FieldSpec spec, YamlNode node, String context,
                                            List<Diagnostic> diagnostics) {
        switch (spec.kind()) {
            case STRING -> {
                if (node instanceof YamlScalar scalar && scalar.value() instanceof String text) {
                    return Optional.of(text);
                }
            }
            case INT -> {
                if (node instanceof YamlScalar scalar
                        && (scalar.value() instanceof Integer || scalar.value() instanceof Long)) {
                    return Optional.of(((Number) scalar.value()).intValue());
                }
            }
            case FLOAT -> {
                if (node instanceof YamlScalar scalar && scalar.value() instanceof Number number) {
                    return Optional.of(number.doubleValue());
                }
            }
            case BOOL -> {
                if (node instanceof YamlScalar scalar && scalar.value() instanceof Boolean value) {
                    return Optional.of(value);
                }
            }
            case ENUM -> {
                if (node instanceof YamlScalar scalar && scalar.value() instanceof String text
                        && spec.enumValues().contains(text)) {
                    return Optional.of(text);
                }
                if (node instanceof YamlScalar scalar && scalar.value() instanceof String text) {
                    diagnostics.add(Diagnostic.error("UY006", node.span(),
                                    context + " `" + spec.name() + "` 取值 `" + text + "` 不合法")
                            .withHint("可选: " + String.join(", ", spec.enumValues())));
                    return Optional.empty();
                }
            }
            default -> {
                diagnostics.add(Diagnostic.error("UY004", node.span(),
                        context + " `" + spec.name() + "` 暂不支持该类型（" + spec.kind().label() + "）"));
                return Optional.empty();
            }
        }

        diagnostics.add(Diagnostic.error("UY004", node.span(),
                context + " `" + spec.name() + "` 期望" + spec.kind().label()));
        return Optional.empty();
    }

    private static String kindOf(YamlNode node) {
        if (node instanceof YamlScalar) {
            return "标量";
        }
        if (node instanceof YamlSeq) {
            return "列表";
        }
        return "映射";
    }
}
