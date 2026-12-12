package com.uniyaml.core.structure;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

import com.uniyaml.core.Diagnostic;
import com.uniyaml.core.Docs;
import com.uniyaml.core.SourceSpan;
import com.uniyaml.core.Suggestions;
import com.uniyaml.core.YamlEntry;
import com.uniyaml.core.YamlMap;
import com.uniyaml.core.YamlNode;
import com.uniyaml.core.YamlScalar;
import com.uniyaml.core.YamlSeq;

/**
 * Parses {@code structures:} and {@code structures_patch:} into raw definitions.
 *
 * <p>Parsing is deliberately split from freezing: a patch may replace the layers or the palette,
 * so the "every character has a block and every row has the same width" checks can only run once
 * all patches have been applied. {@link StructureCatalog} owns that order.
 */
public final class StructureCollector {

    private static final Pattern ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");
    private static final Set<String> FIELDS = Set.of(
            "controller", "layers", "palette", "anchor", "mirror", "rotate");
    private static final Set<String> PATCH_FIELDS = Set.of(
            "id", "controller", "layers", "palette", "anchor", "mirror", "rotate");

    /** A definition as written, before patches and before the pattern is compiled. */
    public static final class Raw {
        String id;
        String controller;
        List<String> layers = new ArrayList<>();
        Map<Character, CellSpec> palette = new LinkedHashMap<>();
        Integer anchorX;
        Integer anchorY;
        Integer anchorZ;
        boolean anchorGiven;
        boolean mirror = true;
        boolean rotate = true;
        SourceSpan span;
        /** The pattern compiled at collection time; null when it did not validate. */
        StructureDef compiled;
        /** A patch changed the fields, so the pattern has to be compiled again. */
        boolean patched;

        public String id() {
            return id;
        }

        public List<String> layers() {
            return layers;
        }
    }

    private StructureCollector() {
    }

    /** One {@code structures:} block: id -> raw definition (already syntactically checked). */
    public static Map<String, Raw> collect(YamlMap node, List<Diagnostic> diagnostics) {
        Map<String, Raw> structures = new LinkedHashMap<>();
        for (YamlEntry entry : node.entries()) {
            if (!ID.matcher(entry.key()).matches()) {
                diagnostics.add(Diagnostic.error("UY130", entry.keySpan(),
                                Docs.fmt("多方块结构 id `", "Multiblock id `") + entry.key()
                                        + Docs.fmt("` 不合法", "` is not a valid id"))
                        .withHint(Docs.fmt("格式为 namespace:path，全小写，例如 uniyaml:blast_stack",
                                "Use namespace:path, lower case, for example uniyaml:blast_stack")));
                continue;
            }
            if (!(entry.value() instanceof YamlMap body)) {
                diagnostics.add(Diagnostic.error("UY004", entry.value().span(),
                        Docs.fmt("结构 `", "Structure `") + entry.key()
                                + Docs.fmt("` 期望映射（controller / layers / palette）",
                                "` expects a mapping (controller / layers / palette)")));
                continue;
            }
            Raw raw = parseBody(entry.key(), body, diagnostics);
            if (raw != null) {
                structures.putIfAbsent(entry.key(), raw);
            }
        }
        return structures;
    }

    private static Raw parseBody(String id, YamlMap body, List<Diagnostic> diagnostics) {
        Raw raw = new Raw();
        raw.id = id;
        raw.span = body.span();
        boolean ok = readFields(raw, body, id, diagnostics, FIELDS, false);
        if (!ok) {
            return null;
        }
        // Validate the pattern here, not only in the catalog: the CLI, the game and the LSP
        // all stop at collection, and a ragged row or an undefined palette character must be
        // reported while the user is still looking at the file. A patch recompiles it later.
        raw.compiled = freeze(raw, diagnostics);
        return raw;
    }

    /**
     * Applies one {@code structures_patch:} entry to a definition.
     *
     * @return true when the patch targeted a known structure
     */
    public static boolean patch(Map<String, Raw> structures, YamlMap patch, List<Diagnostic> diagnostics) {
        String id = stringAt(patch, "id").orElse(null);
        if (id == null) {
            diagnostics.add(Diagnostic.error("UY003", patch.span(),
                    Docs.fmt("结构补丁缺少必填字段 `id`", "A structure patch needs `id`")));
            return false;
        }
        Raw raw = structures.get(id);
        if (raw == null) {
            diagnostics.add(Diagnostic.error("UY136", patch.span(),
                            Docs.fmt("结构补丁指向未定义的结构 `", "Patch targets an unknown structure `")
                                    + id + "`")
                    .withHint(Docs.fmt("可打补丁的结构: ",
                            "Structures that exist: ") + String.join(", ", structures.keySet())));
            return false;
        }
        YamlMap body = patch;
        raw.patched = true;
        readFields(raw, body, id, diagnostics, PATCH_FIELDS, true);
        return true;
    }

    /** Handles every field of a definition or a patch and reports what it cannot understand. */
    private static boolean readFields(Raw raw, YamlMap body, String id, List<Diagnostic> diagnostics,
                                      Set<String> allowed, boolean patch) {
        boolean ok = true;
        for (YamlEntry entry : body.entries()) {
            if ("id".equals(entry.key()) && patch) {
                continue;
            }
            if (!allowed.contains(entry.key())) {
                ok = false;
                StringBuilder hint = new StringBuilder(Docs.fmt("可用字段: ", "Available fields: "))
                        .append(String.join(", ", allowed.stream().sorted().toList()));
                Optional<String> suggestion = Suggestions.closest(entry.key(), allowed);
                if (suggestion.isPresent()) {
                    hint.insert(0, Docs.fmt("你是不是想写 `", "Did you mean `")
                            + suggestion.get() + Docs.fmt("`？\n", "`?\n"));
                }
                diagnostics.add(Diagnostic.error("UY002", entry.keySpan(),
                        Docs.fmt("结构 `", "Structure `") + id + Docs.fmt("` 没有字段 `", "` has no field `")
                                + entry.key() + "`").withHint(hint.toString()));
            }
        }

        Optional<String> controller = stringAt(body, "controller");
        if (controller.isPresent()) {
            if (!ID.matcher(controller.get()).matches()) {
                ok = false;
                diagnostics.add(Diagnostic.error("UY130", body.span(),
                        Docs.fmt("`controller` 不是合法的方块 id: ", "`controller` is not a block id: ")
                                + controller.get()));
            } else {
                raw.controller = controller.get();
            }
        } else if (!patch) {
            ok = false;
            diagnostics.add(Diagnostic.error("UY003", body.span(),
                    Docs.fmt("结构 `", "Structure `") + id
                            + Docs.fmt("` 缺少必填字段 `controller`（用于检测的控制方块）",
                            "` needs `controller`, the block that detects the pattern when used")));
        }

        if (body.entry("layers").isPresent()) {
            List<String> layers = readLayers(body.entry("layers").get(), id, diagnostics);
            if (layers == null) {
                ok = false;
            } else {
                raw.layers = layers;
            }
        } else if (!patch) {
            ok = false;
            diagnostics.add(Diagnostic.error("UY003", body.span(),
                    Docs.fmt("结构 `", "Structure `") + id
                            + Docs.fmt("` 缺少必填字段 `layers`（每层一行字符，从下往上）",
                            "` needs `layers`, one row of characters per layer, bottom first")));
        }

        if (body.entry("palette").isPresent()) {
            Map<Character, CellSpec> palette = readPalette(body.entry("palette").get(), id, diagnostics);
            if (palette == null) {
                ok = false;
            } else if (patch) {
                raw.palette.putAll(palette);
            } else {
                raw.palette = palette;
            }
        } else if (!patch) {
            ok = false;
            diagnostics.add(Diagnostic.error("UY003", body.span(),
                    Docs.fmt("结构 `", "Structure `") + id
                            + Docs.fmt("` 缺少必填字段 `palette`（字符 -> 方块）",
                            "` needs `palette`, a character to block mapping")));
        }

        if (body.entry("anchor").isPresent()) {
            int[] anchor = readAnchor(body.entry("anchor").get().value(), id, diagnostics);
            if (anchor == null) {
                ok = false;
            } else {
                raw.anchorX = anchor[0];
                raw.anchorY = anchor[1];
                raw.anchorZ = anchor[2];
                raw.anchorGiven = true;
            }
        }
        if (body.entry("mirror").isPresent()) {
            raw.mirror = boolAt(body, "mirror").orElse(raw.mirror);
        }
        if (body.entry("rotate").isPresent()) {
            raw.rotate = boolAt(body, "rotate").orElse(raw.rotate);
        }
        return ok;
    }

    private static List<String> readLayers(YamlEntry entry, String id, List<Diagnostic> diagnostics) {
        // A whole-value call is allowed: layers: "${box(3, 2, 3, 'C')}"
        if (entry.value() instanceof YamlScalar scalar && scalar.value() instanceof List<?> list) {
            return layerStrings(list, entry.value(), id, diagnostics);
        }
        if (!(entry.value() instanceof YamlSeq seq)) {
            diagnostics.add(Diagnostic.error("UY004", entry.value().span(),
                    Docs.fmt("结构 `", "Structure `") + id
                            + Docs.fmt("` 的 `layers` 期望字符串列表（每层一行）",
                            "` expects `layers` to be a list of strings, one per layer")));
            return null;
        }
        List<String> layers = new ArrayList<>();
        for (YamlNode item : seq.items()) {
            if (item instanceof YamlScalar scalar) {
                if (scalar.value() instanceof String text) {
                    layers.add(text);
                    continue;
                }
                // A generator call evaluates to a list; splice it in place.
                if (scalar.value() instanceof List<?> list) {
                    List<String> spliced = layerStrings(list, item, id, diagnostics);
                    if (spliced == null) {
                        return null;
                    }
                    layers.addAll(spliced);
                    continue;
                }
            }
            diagnostics.add(Diagnostic.error("UY004", item.span(),
                            Docs.fmt("`layers` 的每一项都必须是字符串（一层字符）",
                                    "Every `layers` item must be a string (one row of characters)"))
                    .withHint(Docs.fmt("生成一层可以写成 \"${ring(2, 'R')}\"",
                            "A generated layer can be written as \"${ring(2, 'R')}\"")));
            return null;
        }
        if (layers.isEmpty()) {
            diagnostics.add(Diagnostic.error("UY131", entry.value().span(),
                    Docs.fmt("结构 `", "Structure `") + id + Docs.fmt("` 的 `layers` 是空的",
                            "` has an empty `layers` list")));
            return null;
        }
        return layers;
    }

    /** Turns the result of a generator call into layer strings. */
    private static List<String> layerStrings(List<?> list, YamlNode at, String id,
                                             List<Diagnostic> diagnostics) {
        List<String> layers = new ArrayList<>(list.size());
        for (Object item : list) {
            if (item instanceof String text) {
                layers.add(text);
            } else {
                diagnostics.add(Diagnostic.error("UY004", at.span(),
                        Docs.fmt("结构 `", "Structure `") + id
                                + Docs.fmt("` 的生成器返回了非字符串的层", "` got a non-string layer from a generator")));
                return null;
            }
        }
        if (layers.isEmpty()) {
            diagnostics.add(Diagnostic.error("UY131", at.span(),
                    Docs.fmt("结构 `", "Structure `") + id
                            + Docs.fmt("` 的生成器返回了空列表", "` got an empty list from a generator")));
            return null;
        }
        return layers;
    }

    private static Map<Character, CellSpec> readPalette(YamlEntry entry, String id,
                                                        List<Diagnostic> diagnostics) {
        if (!(entry.value() instanceof YamlMap map)) {
            diagnostics.add(Diagnostic.error("UY004", entry.value().span(),
                    Docs.fmt("结构 `", "Structure `") + id
                            + Docs.fmt("` 的 `palette` 期望映射（字符 -> 方块）",
                            "` expects `palette` to be a mapping (character to block)")));
            return null;
        }
        Map<Character, CellSpec> palette = new LinkedHashMap<>();
        for (YamlEntry cell : map.entries()) {
            if (cell.key().length() != 1) {
                diagnostics.add(Diagnostic.error("UY135", cell.keySpan(),
                        Docs.fmt("`palette` 的键必须是单个字符，`", "A `palette` key must be one character, `")
                                + cell.key() + Docs.fmt("` 有 ", "` has ") + cell.key().length()
                                + Docs.fmt(" 个字符", " characters")));
                continue;
            }
            char symbol = cell.key().charAt(0);
            if (Character.isWhitespace(symbol)) {
                diagnostics.add(Diagnostic.error("UY135", cell.keySpan(),
                        Docs.fmt("空格已经表示“必须是空气”，不要写进 `palette`",
                                "A space already means air; do not put it in `palette`")));
                continue;
            }
            CellSpec spec = readCell(cell.value(), id, diagnostics);
            if (spec != null) {
                palette.put(symbol, spec);
            }
        }
        return palette;
    }

    private static CellSpec readCell(YamlNode node, String id, List<Diagnostic> diagnostics) {
        if (node instanceof YamlScalar scalar && scalar.value() instanceof String text) {
            String value = text.trim();
            String lower = value.toLowerCase(Locale.ROOT);
            if (lower.equals("air")) {
                return CellSpec.AIR;
            }
            if (lower.equals("any") || lower.equals("*")) {
                return CellSpec.ANY;
            }
            if (value.startsWith("#")) {
                String tag = CellSpec.stripHash(value);
                if (tag.isEmpty() || !ID.matcher(tag).matches()) {
                    diagnostics.add(Diagnostic.error("UY135", node.span(),
                            Docs.fmt("标签 `", "Tag `") + value
                                    + Docs.fmt("` 不合法，应写成 #namespace:path", "` is invalid, write #namespace:path")));
                    return null;
                }
                return CellSpec.tag(tag, Map.of());
            }
            if (!ID.matcher(value).matches()) {
                diagnostics.add(Diagnostic.error("UY135", node.span(),
                                Docs.fmt("`palette` 里的 `", "Palette value `") + value
                                        + Docs.fmt("` 不是方块 id", "` is not a block id"))
                        .withHint(Docs.fmt("写成 namespace:path、#tag、air 或 any",
                                "Write namespace:path, #tag, air or any")));
                return null;
            }
            return CellSpec.block(value, Map.of());
        }
        if (node instanceof YamlMap map) {
            String block = stringAt(map, "block").orElse(null);
            String tag = stringAt(map, "tag").orElse(null);
            Map<String, String> states = readStates(map, diagnostics);
            if (block != null && tag != null) {
                diagnostics.add(Diagnostic.error("UY135", node.span(),
                        Docs.fmt("一格只能写 `block` 或 `tag` 之一",
                                "A cell takes either `block` or `tag`, not both")));
                return null;
            }
            if (block != null) {
                if (!ID.matcher(block).matches()) {
                    diagnostics.add(Diagnostic.error("UY135", node.span(),
                            Docs.fmt("`block` 不是方块 id: ", "`block` is not a block id: ") + block));
                    return null;
                }
                return CellSpec.block(block, states);
            }
            if (tag != null) {
                String stripped = CellSpec.stripHash(tag);
                if (!ID.matcher(stripped).matches()) {
                    diagnostics.add(Diagnostic.error("UY135", node.span(),
                            Docs.fmt("`tag` 不合法: ", "`tag` is invalid: ") + tag));
                    return null;
                }
                return CellSpec.tag(stripped, states);
            }
            diagnostics.add(Diagnostic.error("UY135", node.span(),
                            Docs.fmt("结构 `", "Structure `") + id
                                    + Docs.fmt("` 的格子映射里没有 `block` 或 `tag`",
                                    "` has a cell mapping without `block` or `tag`"))
                    .withHint(Docs.fmt("例如 {block: minecraft:furnace, states: {facing: north}}",
                            "For example {block: minecraft:furnace, states: {facing: north}}")));
            return null;
        }
        diagnostics.add(Diagnostic.error("UY135", node.span(),
                Docs.fmt("`palette` 的值必须是字符串或映射", "A `palette` value must be a string or a mapping")));
        return null;
    }

    private static Map<String, String> readStates(YamlMap map, List<Diagnostic> diagnostics) {
        if (!(map.entry("states").map(YamlEntry::value).orElse(null) instanceof YamlMap states)) {
            return Map.of();
        }
        Map<String, String> values = new LinkedHashMap<>();
        for (YamlEntry entry : states.entries()) {
            String text = scalarText(entry.value());
            if (text == null) {
                diagnostics.add(Diagnostic.error("UY004", entry.value().span(),
                        Docs.fmt("`states` 的值必须是字符串或数字",
                                "A `states` value must be a string or a number")));
                continue;
            }
            values.put(entry.key(), text);
        }
        return values;
    }

    private static int[] readAnchor(YamlNode node, String id, List<Diagnostic> diagnostics) {
        if (!(node instanceof YamlSeq seq) || seq.items().size() != 3) {
            diagnostics.add(Diagnostic.error("UY134", node.span(),
                    Docs.fmt("结构 `", "Structure `") + id
                            + Docs.fmt("` 的 `anchor` 必须是 [x, y, z] 三个整数（从 0 开始）",
                            "` needs `anchor` as [x, y, z], three zero-based integers")));
            return null;
        }
        int[] anchor = new int[3];
        for (int i = 0; i < 3; i++) {
            YamlNode item = seq.items().get(i);
            if (item instanceof YamlScalar scalar && scalar.value() instanceof Number number) {
                anchor[i] = number.intValue();
            } else {
                diagnostics.add(Diagnostic.error("UY134", item.span(),
                        Docs.fmt("`anchor` 的每一项都必须是整数", "Every `anchor` item must be an integer")));
                return null;
            }
        }
        return anchor;
    }

    /** Compiles a patched raw definition into the pattern the matcher uses. */
    public static StructureDef freeze(Raw raw, List<Diagnostic> diagnostics) {
        if (raw.layers.isEmpty()) {
            diagnostics.add(Diagnostic.error("UY131", raw.span,
                    Docs.fmt("结构 `", "Structure `") + raw.id + Docs.fmt("` 没有层", "` has no layers")));
            return null;
        }

        // One layer is one string: its lines are the z rows of that layer, every character is
        // one cell along x. A one-line string is therefore a single row, i.e. a 1-deep layer.
        List<String[]> layerRows = new ArrayList<>();
        int sizeX = -1;
        for (int y = 0; y < raw.layers.size(); y++) {
            String[] rows = splitRows(raw.layers.get(y));
            if (rows.length == 0) {
                diagnostics.add(Diagnostic.error("UY131", raw.span,
                        Docs.fmt("结构 `", "Structure `") + raw.id + Docs.fmt("` 第 ", "` layer ") + (y + 1)
                                + Docs.fmt(" 层是空的", " is empty")));
                return null;
            }
            if (sizeX < 0) {
                sizeX = rows[0].length();
            }
            for (int z = 0; z < rows.length; z++) {
                if (rows[z].length() != sizeX) {
                    diagnostics.add(Diagnostic.error("UY131", raw.span,
                            Docs.fmt("结构 `", "Structure `") + raw.id + Docs.fmt("` 第 ", "` layer ")
                                    + (y + 1) + Docs.fmt(" 层第 ", " row ") + (z + 1)
                                    + Docs.fmt(" 行宽度是 ", " is ") + rows[z].length()
                                    + Docs.fmt("，应该是 ", "; expected ") + sizeX
                                    + Docs.fmt("（同一结构每行长度必须一致）",
                                    " (every row of a structure must have the same width)")));
                    return null;
                }
            }
            layerRows.add(rows);
        }
        if (sizeX <= 0) {
            diagnostics.add(Diagnostic.error("UY131", raw.span,
                    Docs.fmt("结构 `", "Structure `") + raw.id + Docs.fmt("` 的图案是空的", "` has an empty pattern")));
            return null;
        }
        int sizeY = layerRows.size();
        int sizeZ = layerRows.get(0).length;
        for (int y = 0; y < sizeY; y++) {
            if (layerRows.get(y).length != sizeZ) {
                diagnostics.add(Diagnostic.error("UY131", raw.span,
                        Docs.fmt("结构 `", "Structure `") + raw.id + Docs.fmt("` 第 ", "` layer ") + (y + 1)
                                + Docs.fmt(" 层有 ", " has ") + layerRows.get(y).length
                                + Docs.fmt(" 行，与第 1 层的 ", " rows, but layer 1 has ") + sizeZ
                                + Docs.fmt(" 行不一致（每层的行数 = z 方向深度）",
                                " (the number of rows per layer is the depth along z)")));
                return null;
            }
        }

        CellSpec[][][] cells = new CellSpec[sizeY][sizeZ][sizeX];
        Set<Character> used = new LinkedHashSet<>();
        for (int y = 0; y < sizeY; y++) {
            String[] rows = layerRows.get(y);
            for (int z = 0; z < sizeZ; z++) {
                String row = rows[z];
                for (int x = 0; x < sizeX; x++) {
                    char symbol = row.charAt(x);
                    if (symbol == ' ' || symbol == '.') {
                        cells[y][z][x] = CellSpec.AIR;
                        continue;
                    }
                    CellSpec spec = raw.palette.get(symbol);
                    if (spec == null) {
                        diagnostics.add(Diagnostic.error("UY132", raw.span,
                                        Docs.fmt("结构 `", "Structure `") + raw.id + Docs.fmt("` 第 ", "` layer ")
                                                + (y + 1) + Docs.fmt(" 层第 ", " row ") + (z + 1)
                                                + Docs.fmt(" 行用到了字符 `", " uses character `") + symbol
                                                + Docs.fmt("`，但 `palette` 里没有定义它",
                                                "`, which is not defined in `palette`"))
                                .withHint(Docs.fmt("在 `palette` 下加一行 `", "Add `") + symbol
                                        + Docs.fmt(": 方块 id`", ": block-id` under `palette`")));
                        return null;
                    }
                    used.add(symbol);
                    cells[y][z][x] = spec;
                }
            }
        }

        for (Character symbol : raw.palette.keySet()) {
            if (!used.contains(symbol)) {
                diagnostics.add(Diagnostic.warning("UY133", raw.span,
                        Docs.fmt("`palette` 里的 `", "`palette` entry `") + symbol
                                + Docs.fmt("` 没有被任何一层用到", "` is not used by any layer")));
            }
        }

        int anchorX = raw.anchorGiven ? raw.anchorX : sizeX / 2;
        int anchorY = raw.anchorGiven ? raw.anchorY : 0;
        int anchorZ = raw.anchorGiven ? raw.anchorZ : sizeZ / 2;
        if (anchorX < 0 || anchorX >= sizeX || anchorY < 0 || anchorY >= sizeY
                || anchorZ < 0 || anchorZ >= sizeZ) {
            diagnostics.add(Diagnostic.error("UY134", raw.span,
                    Docs.fmt("结构 `", "Structure `") + raw.id
                            + Docs.fmt("` 的 `anchor` 越界: ", "` anchor is outside the box: ")
                            + "[" + anchorX + ", " + anchorY + ", " + anchorZ + "]"
                            + Docs.fmt("，结构大小是 ", ", the box is ") + sizeX + "x" + sizeY + "x" + sizeZ));
            return null;
        }

        StructureDef def = new StructureDef(raw.id, raw.controller, sizeX, sizeY, sizeZ, cells,
                anchorX, anchorY, anchorZ, raw.mirror, raw.rotate, raw.span);

        CellSpec anchorCell = def.anchorCell();
        if (anchorCell.kind() != CellSpec.Kind.BLOCK
                || !raw.controller.equals(anchorCell.id())) {
            diagnostics.add(Diagnostic.warning("UY134", raw.span,
                            Docs.fmt("结构 `", "Structure `") + raw.id
                                    + Docs.fmt("` 的锚点格是 `", "` anchor cell is `") + anchorCell.describe()
                                    + Docs.fmt("`，与控制方块 `", "`, but the controller is `")
                                    + raw.controller + "`")
                    .withHint(Docs.fmt("锚点格应该就是控制方块，否则机器放在那里也检测不到",
                            "The anchor cell should be the controller block itself")));
        }
        return def;
    }

    /** Splits one layer string into z rows; a block scalar's leading/trailing empty lines go. */
    private static String[] splitRows(String layer) {
        String[] rows = layer.split("\r?\n", -1);
        int start = 0;
        int end = rows.length;
        while (start < end && rows[start].isEmpty()) {
            start++;
        }
        while (end > start && rows[end - 1].isEmpty()) {
            end--;
        }
        return java.util.Arrays.copyOfRange(rows, start, end);
    }

    // ---------------------------------------------------------------- small readers

    private static Optional<String> stringAt(YamlMap map, String key) {
        YamlEntry entry = map.entry(key).orElse(null);
        if (entry == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(scalarText(entry.value()));
    }

    private static Optional<Boolean> boolAt(YamlMap map, String key) {
        YamlEntry entry = map.entry(key).orElse(null);
        if (entry == null) {
            return Optional.empty();
        }
        return entry.value() instanceof YamlScalar scalar && scalar.value() instanceof Boolean value
                ? Optional.of(value) : Optional.empty();
    }

    private static String scalarText(YamlNode node) {
        if (node instanceof YamlScalar scalar) {
            Object value = scalar.value();
            if (value instanceof String text) {
                return text;
            }
            if (value instanceof Number || value instanceof Boolean) {
                return String.valueOf(value);
            }
        }
        return null;
    }
}
