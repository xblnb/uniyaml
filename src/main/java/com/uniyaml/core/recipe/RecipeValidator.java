package com.uniyaml.core.recipe;

import com.uniyaml.core.McVersion;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.uniyaml.core.Diagnostic;
import com.uniyaml.core.JsonWriter;
import com.uniyaml.core.YamlEntry;
import com.uniyaml.core.YamlInclude;
import com.uniyaml.core.YamlMap;
import com.uniyaml.core.YamlNode;
import com.uniyaml.core.YamlScalar;
import com.uniyaml.core.YamlSeq;

/**
 * 把 {@code recipes:} 下的 YAML 校验并转换成数据包 JSON。
 *
 * <p>产物是「资源路径 -> JSON 文本」，例如
 * {@code data/uniyaml/recipe/ruby_block.json}。真正的写入交给运行时（虚拟数据包）
 * 或 CLI 的 {@code --emit}，这里保持纯函数，方便测试。</p>
 */
public final class RecipeValidator {

    private static final Pattern ID = Pattern.compile("^[a-z0-9_.-]+:[a-z0-9_./-]+$");

    private RecipeValidator() {
    }

    public static Map<String, String> validate(YamlMap node, List<Diagnostic> diagnostics) {
        Map<String, String> emitted = new LinkedHashMap<>();

        for (YamlEntry entry : node.entries()) {
            String id = entry.key();

            if (!ID.matcher(id).matches()) {
                diagnostics.add(Diagnostic.error("UY021", entry.keySpan(),
                                "配方 id `" + id + "` 不合法")
                        .withHint("格式为 namespace:path，全小写，例如 uniyaml:ruby_block"));
                continue;
            }

            // 拓扑诊断要能指回这条配方所在的 YAML 行
            RecipeSpans.INSTANCE.put(id, entry.keySpan());

            if (!(entry.value() instanceof YamlMap body)) {
                diagnostics.add(Diagnostic.error("UY004", entry.value().span(),
                        "配方 `" + id + "` 期望映射（type + 字段），实际是" + describe(entry.value())));
                continue;
            }

            // 高难度配方的数据包缩写：机械动力序列装配
            YamlEntry assemblyEntry = body.entry("assembly").orElse(null);
            if (assemblyEntry != null) {
                boolean onlyAssembly = body.entries().stream()
                        .allMatch(field -> field.key().equals("assembly"));
                if (!onlyAssembly) {
                    diagnostics.add(Diagnostic.error("UY002", body.span(),
                                    "配方 `" + id + "` 用 `assembly:` 时不能再写其它字段")
                            .withHint("`assembly` 会展开成 create:sequenced_assembly 的完整 JSON"));
                    continue;
                }
                Map<String, Object> json = new LinkedHashMap<>();
                if (RecipeSugar.assembly(id, assemblyEntry, json, diagnostics)) {
                    emitted.put(resourcePath(id), JsonWriter.write(json));
                }
                continue;
            }

            YamlEntry typeEntry = body.entry("type").orElse(null);
            if (typeEntry == null) {
                diagnostics.add(Diagnostic.error("UY003", body.span(),
                                "配方 `" + id + "` 缺少必填字段 `type`")
                        .withHint("例如 type: minecraft:crafting_shaped"));
                continue;
            }
            if (!(typeEntry.value() instanceof YamlScalar scalar) || !(scalar.value() instanceof String typeId)) {
                diagnostics.add(Diagnostic.error("UY004", typeEntry.value().span(),
                        "配方 `" + id + "` 的 type 期望字符串，实际是" + describe(typeEntry.value())));
                continue;
            }

            RecipeType type = RecipeSchemas.get(typeId);
            if (!type.known()) {
                var library = com.uniyaml.core.contract.ContractLibrary.INSTANCE.get(typeId);
                if (library.isEmpty()) {
                    diagnostics.add(Diagnostic.warning("UY020", typeEntry.value().span(),
                                    "配方类型 `" + typeId + "` 未收录，字段不做校验，原样写入数据包")
                            .withHint("内置类型: " + RecipeSchemas.knownCount()
                                    + " 个；给这个类型生成契约: 服务端执行 /uniyaml probe " + typeId));
                }
            }

            Map<String, Object> json = new LinkedHashMap<>();
            json.put("type", typeId);

            if (validateFields(id, typeId, type, body, json, diagnostics)) {
                emitted.put(resourcePath(id), JsonWriter.write(json));
            }
        }

        return emitted;
    }

    // ---------------------------------------------------------------- 字段

    private static boolean validateFields(String id, String typeId, RecipeType type, YamlMap body,
                                          Map<String, Object> json, List<Diagnostic> diagnostics) {
        boolean ok = true;
        boolean lenient = com.uniyaml.core.contract.ContractLibrary.INSTANCE.isLenient();
        Set<String> seen = new LinkedHashSet<>();
        YamlEntry patternEntry = null;

        for (YamlEntry entry : body.entries()) {
            if (entry.key().equals("type")) {
                continue;
            }
            if (entry.key().equals("pattern")) {
                patternEntry = entry;
            }
            seen.add(entry.key());
            String context = "配方 `" + id + "` 的字段 `" + entry.key() + "` ";

            // NeoForge 条件包装：不是配方类型的字段，原样透传
            if (entry.key().equals("neoforge:conditions")) {
                json.put(entry.key(), RecipeSugar.value(entry.key(), entry.value()));
                continue;
            }

            // 有序合成的"九宫格"写法：grid: | 或 pattern 的二维数组
            if ("minecraft:crafting_shaped".equals(typeId)
                    && (entry.key().equals("grid") || entry.key().equals("pattern"))) {
                List<String> rows = gridRows(entry.value(), entry.key(), diagnostics);
                if (rows != null) {
                    seen.add("pattern");
                    patternEntry = entry;
                    json.put("pattern", rows);
                    continue;
                }
                if (entry.key().equals("grid")) {
                    ok = false;
                    continue;
                }
                // pattern 的普通写法交给下面的字段转换报错
            }

            if (!type.known()) {
                Object plain = toPlain(entry.value());
                var contract = com.uniyaml.core.contract.ContractLibrary.INSTANCE.get(typeId);
                if (contract.isPresent()) {
                    // 不可信契约（探针半路放弃 / 无 x-verified / 有 x-notes）只用于补全，
                    // 不产出"字段不存在""元素键不允许"这类结论——那是假报错。
                    if (lenient || !contract.get().reliable()) {
                        json.put(entry.key(), RecipeSugar.value(entry.key(), entry.value()));
                        continue;
                    }
                    var field = contract.get().field(entry.key());
                    if (field.isEmpty()) {
                        if (!com.uniyaml.core.contract.ContractLibrary.INSTANCE.isLenient()) {
                        diagnostics.add(Diagnostic.warning("UY038", entry.keySpan(),
                                        "契约里没有字段 `" + entry.key() + "`，已忽略")
                                .withHint("契约字段: " + String.join(", ", contract.get().fieldNames())));
                    }
                        continue;
                    } else if (com.uniyaml.core.contract.JsonShape.of(plain) != field.get().shape()) {
                        diagnostics.add(Diagnostic.warning("UY039", entry.value().span(),
                                "字段 `" + entry.key() + "` 形状与契约不符"));
                    } else if (!field.get().elementKeys().isEmpty() && plain instanceof List<?> list) {
                        // 契约带元素键集合时，检查数组元素的字段名（Create 的 results 用 id 而不是 item）
                        for (Object item : list) {
                            if (!(item instanceof Map<?, ?> element)) {
                                continue;
                            }
                            for (Object key : element.keySet()) {
                                if (!field.get().elementKeys().contains(String.valueOf(key))) {
                                    if (!lenient) {
                                        diagnostics.add(Diagnostic.warning("UY048", entry.value().span(),
                                                    "字段 `" + entry.key() + "` 的元素里有 `" + key
                                                            + "`，不在契约允许的键里")
                                            .withHint("该字段元素可用键: "
                                                    + String.join(", ", field.get().elementKeys())));
                                    }
                                }
                            }
                        }
                    }
                }
                // 未知/模组类型：原文做契约校验，写进数据包时套用简写展开
                json.put(entry.key(), RecipeSugar.value(entry.key(), entry.value()));
                continue;
            }

            RecipeField spec = type.fields().stream()
                    .filter(field -> field.name().equals(entry.key()))
                    .findFirst()
                    .orElse(null);

            if (spec == null) {
                ok = false;
                diagnostics.add(unknownField(id, type, entry));
                continue;
            }

            Conversion conversion = convert(spec, entry.value(), context, diagnostics);
            if (conversion.ok()) {
                json.put(entry.key(), conversion.value());
            } else {
                ok = false;
            }
        }

        if (type.known()) {
            for (RecipeField field : type.fields()) {
                if (field.required() && !seen.contains(field.name())) {
                    ok = false;
                    diagnostics.add(Diagnostic.error("UY003", body.span(),
                                    "配方 `" + id + "` 缺少必填字段 `" + field.name() + "`")
                            .withHint("该类型必填字段: " + requiredNames(type)));
                }
            }
        } else {
            // 未内置的类型：如果加载了自动契约，就按契约检查必填
            var contract = com.uniyaml.core.contract.ContractLibrary.INSTANCE.get(typeId);
            if (contract.isPresent() && !lenient) {
                for (var field : contract.get().fields()) {
                    if (field.required() && !seen.contains(field.name())) {
                        ok = false;
                        diagnostics.add(Diagnostic.error("UY003", body.span(),
                                        "配方 `" + id + "` 缺少契约要求的必填字段 `" + field.name() + "`")
                                .withHint("该类型的契约字段: " + String.join(", ", contract.get().fieldNames())));
                    }
                }
            }
        }

        if (ok) {
            // 引用完整性：物品/标签是否存在（有注册表快照时生效）；位置精确到具体值
            ReferenceChecker.check(body, diagnostics);
            ok = crossCheckShaped(id, json,
                    patternEntry == null ? body.span() : patternEntry.value().span(), diagnostics);
        }
        return ok;
    }

    /**
     * 解析"九宫格"：{@code grid: |} 的文本块，或 {@code pattern} 的二维数组。
     * 普通的一维 pattern 列表返回 null，交回原有校验。
     */
    private static List<String> gridRows(YamlNode node, String field, List<Diagnostic> diagnostics) {
        List<String> rows = new ArrayList<>();
        if (node instanceof YamlScalar scalar && scalar.value() instanceof String text) {
            for (String line : text.split("\n", -1)) {
                String row = line.stripTrailing();
                if (!row.isEmpty()) {
                    rows.add(row);
                }
            }
        } else if (node instanceof YamlSeq seq && !seq.items().isEmpty()
                && seq.items().stream().allMatch(item -> item instanceof YamlSeq)) {
            for (YamlNode rowNode : seq.items()) {
                StringBuilder row = new StringBuilder();
                for (YamlNode cell : ((YamlSeq) rowNode).items()) {
                    if (cell instanceof YamlScalar cellScalar && cellScalar.value() != null) {
                        row.append(cellScalar.value());
                    }
                }
                rows.add(row.toString());
            }
        } else {
            return null;
        }

        boolean valid = !rows.isEmpty() && rows.size() <= 3
                && rows.stream().allMatch(row -> !row.isEmpty() && row.length() <= 3);
        if (!valid) {
            diagnostics.add(Diagnostic.error("UY023", node.span(),
                            "`" + field + "` 的九宫格必须是 1–3 行，每行 1–3 个字符")
                    .withHint("例如：\n  grid: |\n    QLQ\n    LOL\n    QLQ"));
            return null;
        }
        return List.copyOf(rows);
    }

    /** pattern 里出现的字符必须在 key 里定义（空格除外）。 */
    private static boolean crossCheckShaped(String id, Map<String, Object> json,
                                            com.uniyaml.core.SourceSpan anchor, List<Diagnostic> diagnostics) {
        if (!"minecraft:crafting_shaped".equals(json.get("type"))) {
            return true;
        }
        Object pattern = json.get("pattern");
        Object key = json.get("key");
        if (!(pattern instanceof List<?> rows) || !(key instanceof Map<?, ?> symbols)) {
            return true;
        }

        Set<String> defined = symbols.keySet().stream().map(String::valueOf).collect(Collectors.toSet());
        Set<String> missing = new LinkedHashSet<>();

        for (Object row : rows) {
            for (char symbol : String.valueOf(row).toCharArray()) {
                if (symbol != ' ' && !defined.contains(String.valueOf(symbol))) {
                    missing.add(String.valueOf(symbol));
                }
            }
        }

        if (missing.isEmpty()) {
            return true;
        }

        diagnostics.add(Diagnostic.error("UY023", anchor,
                        "配方 `" + id + "` 的 pattern 使用了未定义的符号: " + String.join(", ", missing))
                .withHint("key 里已定义: " + String.join(", ", defined)));
        return false;
    }

    private static Diagnostic unknownField(String id, RecipeType type, YamlEntry entry) {
        StringBuilder hint = new StringBuilder("该类型可用字段: ")
                .append(String.join(", ", type.fieldNames()));
        Optional<String> suggestion = com.uniyaml.core.Suggestions.closest(entry.key(), type.fieldNames());
        if (suggestion.isPresent()) {
            hint.insert(0, "你是不是想写 `" + suggestion.get() + "`？\n");
        }
        return Diagnostic.error("UY002", entry.keySpan(),
                "配方 `" + id + "` 的类型没有字段 `" + entry.key() + "`").withHint(hint.toString());
    }

    private static String requiredNames(RecipeType type) {
        return type.fields().stream()
                .filter(RecipeField::required)
                .map(RecipeField::name)
                .collect(Collectors.joining(", "));
    }

    // ---------------------------------------------------------------- 类型转换

    private record Conversion(boolean ok, Object value) {

        static Conversion of(Object value) {
            return new Conversion(true, value);
        }

        static Conversion invalid() {
            return new Conversion(false, null);
        }
    }

    private static Conversion convert(RecipeField spec, YamlNode node, String context,
                                      List<Diagnostic> diagnostics) {
        return switch (spec.kind()) {
            case STRING -> {
                if (node instanceof YamlScalar scalar && scalar.value() instanceof String text) {
                    yield Conversion.of(text);
                }
                yield fail(typeMismatch(spec.kind(), context, node, diagnostics));
            }
            case INT -> {
                if (node instanceof YamlScalar scalar
                        && (scalar.value() instanceof Integer || scalar.value() instanceof Long)) {
                    yield Conversion.of(((Number) scalar.value()).intValue());
                }
                yield fail(typeMismatch(spec.kind(), context, node, diagnostics));
            }
            case FLOAT -> {
                if (node instanceof YamlScalar scalar && scalar.value() instanceof Number number) {
                    yield Conversion.of(number.doubleValue());
                }
                yield fail(typeMismatch(spec.kind(), context, node, diagnostics));
            }
            case BOOL -> {
                if (node instanceof YamlScalar scalar && scalar.value() instanceof Boolean value) {
                    yield Conversion.of(value);
                }
                yield fail(typeMismatch(spec.kind(), context, node, diagnostics));
            }
            case ENUM -> {
                if (node instanceof YamlScalar scalar && scalar.value() instanceof String text) {
                    if (spec.enumValues().contains(text)) {
                        yield Conversion.of(text);
                    }
                    diagnostics.add(Diagnostic.error("UY006", node.span(),
                                    context + "取值 `" + text + "` 不合法")
                            .withHint("可选: " + String.join(", ", spec.enumValues())));
                    yield Conversion.invalid();
                }
                yield fail(typeMismatch(spec.kind(), context, node, diagnostics));
            }
            case INGREDIENT -> ingredient(node, context, diagnostics);
            case INGREDIENT_LIST -> ingredientList(node, context, diagnostics);
            case ITEM_STACK -> itemStack(node, context, diagnostics);
            case KEY_MAP -> keyMap(node, context, diagnostics);
            case PATTERN -> pattern(node, context, diagnostics);
        };
    }

    private static Conversion ingredient(YamlNode node, String context, List<Diagnostic> diagnostics) {
        if (node instanceof YamlScalar scalar && scalar.value() instanceof String text) {
            return Conversion.of(text.startsWith("#")
                    ? Map.of("tag", text.substring(1))
                    : Map.of("item", text));
        }

        if (node instanceof YamlSeq seq) {
            List<Object> children = new ArrayList<>();
            boolean ok = true;
            for (YamlNode item : seq.items()) {
                Conversion child = ingredient(item, context, diagnostics);
                if (child.ok()) {
                    children.add(child.value());
                } else {
                    ok = false;
                }
            }
            return ok ? Conversion.of(List.copyOf(children)) : Conversion.invalid();
        }

        if (node instanceof YamlMap map) {
            YamlEntry item = map.entry("item").orElse(null);
            YamlEntry tag = map.entry("tag").orElse(null);

            if (item != null && tag != null) {
                diagnostics.add(Diagnostic.error("UY024", map.span(),
                        context + "不能同时写 item 和 tag"));
                return Conversion.invalid();
            }
            if (item != null) {
                return stringValue(item, "item", context, diagnostics)
                        .map(value -> Conversion.of(Map.of("item", value)))
                        .orElseGet(Conversion::invalid);
            }
            if (tag != null) {
                return stringValue(tag, "tag", context, diagnostics)
                        .map(value -> Conversion.of(Map.of("tag", value)))
                        .orElseGet(Conversion::invalid);
            }
            // 自定义原料是 dispatch 形式：必须带 type，否则视为写错
            if (map.entry("type").isPresent()) {
                return Conversion.of(toPlain(map));
            }

            diagnostics.add(Diagnostic.error("UY024", map.span(),
                            context + "原料映射必须包含 `item` 或 `tag`，实际键: "
                                    + map.entries().stream().map(YamlEntry::key).collect(Collectors.joining(", ")))
                    .withHint("例如 {item: minecraft:stick}、{tag: minecraft:planks}；"
                            + "自定义原料需要 type 字段"));
            return Conversion.invalid();
        }

        diagnostics.add(Diagnostic.error("UY024", node.span(),
                        context + "期望原料（字符串 / {item|tag} / 数组），实际是" + describe(node))
                .withHint("例如 \"minecraft:stick\"、\"#minecraft:planks\" 或 {tag: minecraft:planks}"));
        return Conversion.invalid();
    }

    private static Conversion ingredientList(YamlNode node, String context, List<Diagnostic> diagnostics) {
        if (!(node instanceof YamlSeq seq)) {
            return fail(typeMismatch(RecipeKind.INGREDIENT_LIST, context, node, diagnostics));
        }
        if (seq.items().isEmpty() || seq.items().size() > 9) {
            diagnostics.add(Diagnostic.error("UY024", node.span(),
                    context + "原料数量应为 1~9 个，实际 " + seq.items().size() + " 个"));
            return Conversion.invalid();
        }

        List<Object> result = new ArrayList<>();
        boolean ok = true;
        for (YamlNode item : seq.items()) {
            Conversion child = ingredient(item, context, diagnostics);
            if (child.ok()) {
                result.add(child.value());
            } else {
                ok = false;
            }
        }
        return ok ? Conversion.of(List.copyOf(result)) : Conversion.invalid();
    }

    private static Conversion itemStack(YamlNode node, String context, List<Diagnostic> diagnostics) {
        if (node instanceof YamlScalar scalar && scalar.value() instanceof String text) {
            return Conversion.of(Map.of(McVersion.current().stackKey(), text));
        }

        if (node instanceof YamlMap map) {
            YamlEntry idEntry = map.entry("id").orElse(map.entry("item").orElse(null));
            if (idEntry == null) {
                diagnostics.add(Diagnostic.error("UY003", map.span(),
                                context + "缺少 `id`（物品 id）")
                        .withHint("也可以简写成字符串，例如 \"minecraft:stick\" 或 {item: stick, count: 2}"));
                return Conversion.invalid();
            }

            Optional<String> id = stringValue(idEntry, "id", context, diagnostics);
            if (id.isEmpty()) {
                return Conversion.invalid();
            }

            Map<String, Object> stack = new LinkedHashMap<>();
            stack.put(McVersion.current().stackKey(), id.get());

            boolean ok = true;
            for (YamlEntry entry : map.entries()) {
                switch (entry.key()) {
                    case "id", "item" -> {
                        // 已处理
                    }
                    case "count" -> {
                        if (entry.value() instanceof YamlScalar scalar
                                && (scalar.value() instanceof Integer || scalar.value() instanceof Long)) {
                            int count = ((Number) scalar.value()).intValue();
                            if (count < 1 || count > 99) {
                                diagnostics.add(Diagnostic.error("UY024", entry.value().span(),
                                        context + "count 应在 1~99 之间，实际 " + count));
                                ok = false;
                            } else {
                                // 显式写了就保留，哪怕等于 1——回环导出时不会丢信息
                                stack.put("count", count);
                            }
                        } else {
                            diagnostics.add(typeMismatch(RecipeKind.INT, context, entry.value(), diagnostics));
                            ok = false;
                        }
                    }
                    default -> stack.put(entry.key(), toPlain(entry.value()));
                }
            }
            return ok ? Conversion.of(stack) : Conversion.invalid();
        }

        diagnostics.add(Diagnostic.error("UY024", node.span(),
                        context + "期望物品（字符串或映射），实际是" + describe(node))
                .withHint("例如 \"minecraft:stick\" 或 {item: minecraft:stick, count: 2}"));
        return Conversion.invalid();
    }

    private static Conversion keyMap(YamlNode node, String context, List<Diagnostic> diagnostics) {
        if (!(node instanceof YamlMap map)) {
            return fail(typeMismatch(RecipeKind.KEY_MAP, context, node, diagnostics));
        }

        Map<String, Object> result = new LinkedHashMap<>();
        boolean ok = true;

        for (YamlEntry entry : map.entries()) {
            if (entry.key().length() != 1) {
                diagnostics.add(Diagnostic.error("UY024", entry.keySpan(),
                        context + "符号 `" + entry.key() + "` 必须是单个字符"));
                ok = false;
                continue;
            }
            Conversion ingredient = ingredient(entry.value(), context, diagnostics);
            if (ingredient.ok()) {
                result.put(entry.key(), ingredient.value());
            } else {
                ok = false;
            }
        }
        return ok ? Conversion.of(result) : Conversion.invalid();
    }

    private static Conversion pattern(YamlNode node, String context, List<Diagnostic> diagnostics) {
        if (!(node instanceof YamlSeq seq)) {
            return fail(typeMismatch(RecipeKind.PATTERN, context, node, diagnostics));
        }

        List<String> rows = new ArrayList<>();
        boolean ok = true;

        for (YamlNode item : seq.items()) {
            if (!(item instanceof YamlScalar scalar) || !(scalar.value() instanceof String row)) {
                diagnostics.add(typeMismatch(RecipeKind.STRING, context + "的每一行", item, diagnostics));
                ok = false;
                continue;
            }
            if (row.isEmpty() || row.length() > 3) {
                diagnostics.add(Diagnostic.error("UY023", item.span(),
                        context + "每行长度应为 1~3，实际 " + row.length()));
                ok = false;
                continue;
            }
            rows.add(row);
        }

        if (rows.size() < 1 || rows.size() > 3) {
            diagnostics.add(Diagnostic.error("UY023", node.span(),
                    context + "行数应为 1~3，实际 " + rows.size()));
            ok = false;
        }

        int width = rows.isEmpty() ? 0 : rows.get(0).length();
        for (String row : rows) {
            if (row.length() != width) {
                diagnostics.add(Diagnostic.error("UY023", node.span(),
                        context + "每行长度必须一致，出现 " + width + " 和 " + row.length()));
                ok = false;
                break;
            }
        }

        return ok ? Conversion.of(List.copyOf(rows)) : Conversion.invalid();
    }

    // ---------------------------------------------------------------- 工具

    private static Optional<String> stringValue(YamlEntry entry, String field, String context,
                                                List<Diagnostic> diagnostics) {
        if (entry.value() instanceof YamlScalar scalar && scalar.value() instanceof String text) {
            return Optional.of(text);
        }
        diagnostics.add(Diagnostic.error("UY004", entry.value().span(),
                context + "的 `" + field + "` 期望字符串，实际是" + describe(entry.value())));
        return Optional.empty();
    }

    private static Conversion fail(Diagnostic ignored) {
        return Conversion.invalid();
    }

    private static Diagnostic typeMismatch(RecipeKind expected, String context, YamlNode node,
                                           List<Diagnostic> diagnostics) {
        Diagnostic diagnostic = Diagnostic.error("UY004", node.span(),
                context + "期望" + expected.label() + "，实际是" + describe(node));
        diagnostics.add(diagnostic);
        return diagnostic;
    }

    private static Object toPlain(YamlNode node) {
        return switch (node) {
            case YamlScalar scalar -> scalar.value();
            case YamlSeq seq -> seq.items().stream().map(RecipeValidator::toPlain).toList();
            case YamlMap map -> {
                Map<String, Object> result = new LinkedHashMap<>();
                for (YamlEntry entry : map.entries()) {
                    result.put(entry.key(), toPlain(entry.value()));
                }
                yield result;
            }
            case YamlInclude include -> null;
        };
    }

    static String resourcePath(String id) {
        int colon = id.indexOf(':');
        return McVersion.current().dataPath(id.substring(0, colon), "recipe", id.substring(colon + 1));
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
                default -> scalar.value().getClass().getSimpleName();
            };
            case YamlSeq seq -> "列表（" + seq.items().size() + " 项）";
            case YamlMap map -> "映射（" + map.entries().size() + " 个键）";
            case YamlInclude include -> "include `" + include.target() + "`";
        };
    }
}
