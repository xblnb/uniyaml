package com.uniyaml.core.content;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

import com.uniyaml.core.Diagnostic;
import com.uniyaml.core.JsonWriter;
import com.uniyaml.core.Suggestions;
import com.uniyaml.core.YamlEntry;
import com.uniyaml.core.YamlMap;
import com.uniyaml.core.YamlNode;
import com.uniyaml.core.YamlScalar;
import com.uniyaml.core.YamlSeq;

/**
 * 物品 / 方块的校验与资产生成。
 *
 * <p>与配方不同，这里必须<b>跨文件聚合</b>：同一个标签会被多个文件往里加东西，
 * 所以生成放在所有脚本编译完之后统一做（见 {@link com.uniyaml.core.DatapackEmitter}）。</p>
 *
 * <p>1.21.1 的资源路径：物品模型 {@code assets/<ns>/models/item/<path>.json}，
 * 方块 {@code blockstates/<path>.json} + {@code models/block/<path>.json}，
 * 标签 {@code data/<ns>/tags/item|block/<path>.json}。</p>
 */
public final class ContentCollector {

    private static final Pattern ID = Pattern.compile("^[a-z0-9_.-]+:[a-z0-9_./-]+$");
    private static final List<String> RARITIES = List.of("common", "uncommon", "rare", "epic");

    private static final Set<String> ITEM_FIELDS = Set.of("model", "texture", "stack", "rarity",
            "durability", "food", "tool", "tier", "fire_resistant", "unbreakable", "glint",
            "attributes", "name", "lore", "lang", "tags");
    private static final Set<String> BLOCK_FIELDS = Set.of("model", "texture", "model_type", "block_type",
            "hardness", "resistance", "light", "sound", "requires_tool", "lang", "tags", "item_tags");

    private static final List<String> TOOLS = List.of("sword", "pickaxe", "axe", "shovel", "hoe");
    private static final List<String> TIERS =
            List.of("wooden", "stone", "iron", "gold", "diamond", "netherite");
    /** 已支持的复合类型；其余在解析阶段明确拒绝（UY060），而不是悄悄退化成方块。 */
    private static final List<String> BLOCK_TYPES = List.of("slab", "falling", "pressure_plate",
            "stairs", "fence", "wall", "button");
    private static final List<String> BLOCK_TYPES_ROADMAP = List.of();

    private static final List<String> SOUNDS = List.of("stone", "wood", "gravel", "grass", "sand",
            "wool", "glass", "metal", "plant", "snow", "ladder", "bamboo", "deepslate",
            "netherite_block", "mud");

    private ContentCollector() {
    }

    // ---------------------------------------------------------------- 解析

    public static Map<String, ItemDef> collectItems(YamlMap node, List<Diagnostic> diagnostics) {
        Map<String, ItemDef> items = new LinkedHashMap<>();

        for (YamlEntry entry : node.entries()) {
            if (!ID.matcher(entry.key()).matches()) {
                diagnostics.add(Diagnostic.error("UY021", entry.keySpan(),
                                "物品 id `" + entry.key() + "` 不合法")
                        .withHint("格式为 namespace:path，全小写，例如 uniyaml:ruby"));
                continue;
            }
            if (!(entry.value() instanceof YamlMap body)) {
                diagnostics.add(Diagnostic.error("UY004", entry.value().span(),
                        "物品 `" + entry.key() + "` 期望映射，实际是" + kindOf(entry.value())));
                continue;
            }

            Fields fields = new Fields(body, "物品 `" + entry.key() + "` ", ITEM_FIELDS, diagnostics);
            String model = fields.string("model").orElse(null);
            String texture = fields.string("texture").orElse(null);
            Integer stack = fields.integer("stack", 1, 64).orElse(null);
            String rarity = fields.enumValue("rarity", RARITIES).orElse(null);
            Integer durability = fields.integer("durability", 1, 1_000_000).orElse(null);
            FoodDef food = fields.food("food");
            String tool = fields.enumValue("tool", TOOLS).orElse(null);
            String tier = fields.enumValue("tier", TIERS).orElse(null);
            Map<String, String> lang = fields.stringMap("lang");
            List<String> tags = fields.stringList("tags");
            fields.checkUnknown();

            if (texture == null && model == null) {
                diagnostics.add(Diagnostic.warning("UY030", entry.value().span(),
                                "物品 `" + entry.key() + "` 未指定 `texture`，将引用 `"
                                        + namespaceOf(entry.key()) + ":item/" + pathOf(entry.key()) + "`")
                        .withHint("贴图由资源包提供：assets/" + namespaceOf(entry.key()) + "/textures/item/"
                                + pathOf(entry.key()) + ".png；也可写 `texture: minecraft:item/xxx` 复用原版贴图"));
            }

            if (tool != null && tier == null) {
                fields.fail("的 `tool` 需要同时指定 `tier`");
            }
            if (tool == null && tier != null) {
                fields.fail("的 `tier` 只能和 `tool` 一起用");
            }

            if (!modelRequired(fields, entry.key(), model, texture)) {
                continue;
            }
            if (!fields.ok()) {
                continue;
            }

            Boolean fireResistant = fields.bool("fire_resistant").orElse(null);
            Boolean unbreakable = fields.bool("unbreakable").orElse(null);
            Boolean glint = fields.bool("glint").orElse(null);
            List<AttrMod> attributes = parseAttributes(body, diagnostics);
            String name = fields.string("name").orElse(null);
            List<String> lore = new ArrayList<>();
            YamlEntry loreEntry = body.entry("lore").orElse(null);
            if (loreEntry != null) {
                if (loreEntry.value() instanceof YamlSeq loreSeq) {
                    for (YamlNode line : loreSeq.items()) {
                        if (line instanceof YamlScalar scalar
                                && scalar.value() instanceof String text) {
                            lore.add(text);
                        } else {
                            fields.fail("的 `lore` 每项都应是字符串");
                        }
                    }
                } else {
                    fields.fail("的 `lore` 期望列表");
                }
            }

            if (com.uniyaml.core.registry.ClientAssetsSnapshot.INSTANCE.loaded()) {
                if (texture != null
                        && !com.uniyaml.core.registry.ClientAssetsSnapshot.INSTANCE
                                .hasTexture(texture)) {
                    diagnostics.add(Diagnostic.warning("UY096", entry.value().span(),
                                    "纹理 `" + texture + "` 不在客户端资源清单里")
                            .withHint("启动一次客户端刷新 client.json"));
                }
                if (model != null
                        && !com.uniyaml.core.registry.ClientAssetsSnapshot.INSTANCE
                                .hasModel(model)) {
                    diagnostics.add(Diagnostic.warning("UY096", entry.value().span(),
                                    "模型 `" + model + "` 不在客户端资源清单里")
                            .withHint("启动一次客户端刷新 client.json"));
                }
            }

            items.put(entry.key(), new ItemDef(entry.key(), model, texture, stack, rarity,
                    durability, food, tool, tier, fireResistant, unbreakable, glint, attributes,
                    name, lore, lang, tags, entry.value().span()));
        }

        return items;
    }

    public static Map<String, BlockDef> collectBlocks(YamlMap node, List<Diagnostic> diagnostics) {
        Map<String, BlockDef> blocks = new LinkedHashMap<>();

        for (YamlEntry entry : node.entries()) {
            if (!ID.matcher(entry.key()).matches()) {
                diagnostics.add(Diagnostic.error("UY021", entry.keySpan(),
                                "方块 id `" + entry.key() + "` 不合法")
                        .withHint("格式为 namespace:path，全小写，例如 uniyaml:ruby_block"));
                continue;
            }
            if (!(entry.value() instanceof YamlMap body)) {
                diagnostics.add(Diagnostic.error("UY004", entry.value().span(),
                        "方块 `" + entry.key() + "` 期望映射，实际是" + kindOf(entry.value())));
                continue;
            }

            Fields fields = new Fields(body, "方块 `" + entry.key() + "` ", BLOCK_FIELDS, diagnostics);
            String model = fields.string("model").orElse(null);
            String texture = fields.string("texture").orElse(null);
            String modelType = fields.string("model_type").orElse("cube_all");
            String blockType = fields.string("block_type").orElse(null);
            if (blockType != null && BLOCK_TYPES_ROADMAP.contains(blockType)) {
                diagnostics.add(Diagnostic.error("UY060", entry.keySpan(),
                                "`block_type: " + blockType + "` 还没有实现")
                        .withHint("当前支持: " + String.join(", ", BLOCK_TYPES)
                                + "；" + blockType + " 需要完整变体表，列入下一版"));
                continue;
            }
            if (blockType != null && !BLOCK_TYPES.contains(blockType)) {
                diagnostics.add(Diagnostic.error("UY002", entry.keySpan(),
                                "`block_type` 不支持 `" + blockType + "`")
                        .withHint("可用: " + String.join(", ", BLOCK_TYPES)));
                continue;
            }
            Float hardness = fields.decimal("hardness", 0f, 100f).orElse(null);
            Float resistance = fields.decimal("resistance", 0f, 1000f).orElse(null);
            Integer light = fields.integer("light", 0, 15).orElse(null);
            String sound = fields.enumValue("sound", SOUNDS).orElse(null);
            Boolean requiresTool = fields.bool("requires_tool").orElse(null);
            Map<String, String> lang = fields.stringMap("lang");
            List<String> tags = fields.stringList("tags");
            List<String> itemTags = fields.stringList("item_tags");
            fields.checkUnknown();

            if (texture == null && model == null) {
                diagnostics.add(Diagnostic.warning("UY030", entry.value().span(),
                                "方块 `" + entry.key() + "` 未指定 `texture`，将引用 `"
                                        + namespaceOf(entry.key()) + ":block/" + pathOf(entry.key()) + "`")
                        .withHint("贴图由资源包提供：assets/" + namespaceOf(entry.key()) + "/textures/block/"
                                + pathOf(entry.key()) + ".png；也可写 `texture: minecraft:block/xxx` 复用原版贴图"));
            }

            if (!modelRequired(fields, entry.key(), model, texture)) {
                continue;
            }
            if (!fields.ok()) {
                continue;
            }

            blocks.put(entry.key(), new BlockDef(entry.key(), model, texture, modelType, blockType,
                    hardness, resistance, light, sound, requiresTool,
                    lang, tags, itemTags, entry.value().span()));
        }

        return blocks;
    }

    /**
     * 模型来源校验：{@code model} 与 {@code texture} 互斥。
     *
     * <p>{@code texture} 可以省略——此时默认引用 {@code ns:item|block/<path>}，
     * 由资源包提供贴图；我们已经发了 UY030 警告说明该放哪。</p>
     */
    private static boolean modelRequired(Fields fields, String id, String model, String texture) {
        if (model != null && texture != null) {
            fields.fail("model 和 texture 只能二选一");
            return false;
        }
        return true;
    }

    private static String namespaceOf(String id) {
        return id.substring(0, id.indexOf(':'));
    }

    private static String pathOf(String id) {
        return id.substring(id.indexOf(':') + 1);
    }

    // ---------------------------------------------------------------- 生成

    public static Map<String, String> emit(Collection<ItemDef> items, Collection<BlockDef> blocks) {
        Map<String, String> files = new LinkedHashMap<>();
        Map<String, Map<String, String>> langFiles = new LinkedHashMap<>();
        Map<String, List<String>> itemTags = new LinkedHashMap<>();
        Map<String, List<String>> blockTags = new LinkedHashMap<>();

        for (ItemDef item : items) {
            String namespace = item.namespace();
            String path = item.path();

            files.put("assets/" + namespace + "/models/item/" + path + ".json",
                    JsonWriter.write(itemModel(item)));

            item.lang().forEach((code, text) -> langFiles
                    .computeIfAbsent("assets/" + namespace + "/lang/" + code + ".json", key -> new LinkedHashMap<>())
                    .put("item." + namespace + "." + path, text));

            for (String tag : item.tags()) {
                itemTags.computeIfAbsent(tagFile("item", tag), key -> new ArrayList<>()).add(item.id());
            }
        }

        for (BlockDef block : blocks) {
            String namespace = block.namespace();
            String path = block.path();
            String modelRef = block.model() != null ? block.model() : namespace + ":block/" + path;

            emitBlock(files, block, namespace, path, modelRef);

            block.lang().forEach((code, text) -> langFiles
                    .computeIfAbsent("assets/" + namespace + "/lang/" + code + ".json", key -> new LinkedHashMap<>())
                    .put("block." + namespace + "." + path, text));

            for (String tag : block.tags()) {
                blockTags.computeIfAbsent(tagFile("block", tag), key -> new ArrayList<>()).add(block.id());
            }
            for (String tag : block.itemTags()) {
                itemTags.computeIfAbsent(tagFile("item", tag), key -> new ArrayList<>()).add(block.id());
            }
        }

        itemTags.forEach((path, values) -> files.put(path, JsonWriter.write(tagJson(values))));
        blockTags.forEach((path, values) -> files.put(path, JsonWriter.write(tagJson(values))));
        langFiles.forEach((path, entries) -> files.put(path, JsonWriter.write(entries)));

        return files;
    }

    private static Map<String, Object> itemModel(ItemDef item) {
        // 用 LinkedHashMap：Map.of 的迭代顺序未定义，会让生成物在不同 JVM 上抖动、git diff 变脏
        Map<String, Object> model = new LinkedHashMap<>();
        if (item.model() != null) {
            model.put("parent", item.model());
            return model;
        }
        model.put("parent", "minecraft:item/generated");
        Map<String, Object> textures = new LinkedHashMap<>();
        textures.put("layer0", item.texture() != null ? item.texture()
                : item.namespace() + ":item/" + item.path());
        model.put("textures", textures);
        return model;
    }

    private static Map<String, Object> blockModel(BlockDef block) {
        Map<String, Object> model = new LinkedHashMap<>();
        if (block.model() != null) {
            model.put("parent", block.model());
            return model;
        }
        model.put("parent", "minecraft:block/" + block.modelType());
        Map<String, Object> textures = new LinkedHashMap<>();
        textures.put("all", block.texture() != null ? block.texture()
                : block.namespace() + ":block/" + block.path());
        model.put("textures", textures);
        return model;
    }

    /** 按 block_type 生成方块状态与模型：slab / pressure_plate / falling。 */
    private static void emitBlock(Map<String, String> files, BlockDef block, String namespace,
                                  String path, String modelRef) {
        String type = block.blockType() == null ? "basic" : block.blockType();
        String texture = block.texture() != null ? block.texture() : modelRef;
        String states = "assets/" + namespace + "/blockstates/" + path + ".json";
        String models = "assets/" + namespace + "/models/block/" + path;
        String itemModel = "assets/" + namespace + "/models/item/" + path + ".json";

        switch (type) {
            case "slab" -> {
                files.put(models + ".json", JsonWriter.write(model("minecraft:block/slab",
                        com.uniyaml.core.JsonObjects.object("bottom", texture, "top", texture, "side", texture))));
                files.put(models + "_top.json", JsonWriter.write(model("minecraft:block/slab_top",
                        com.uniyaml.core.JsonObjects.object("bottom", texture, "top", texture, "side", texture))));
                files.put(models + "_double.json", JsonWriter.write(model("minecraft:block/cube_all",
                        Map.of("all", texture))));
                Map<String, Object> variants = new LinkedHashMap<>();
                variants.put("type=bottom", Map.of("model", namespace + ":block/" + path));
                variants.put("type=top", Map.of("model", namespace + ":block/" + path + "_top"));
                variants.put("type=double", Map.of("model", namespace + ":block/" + path + "_double"));
                files.put(states, JsonWriter.write(Map.of("variants", variants)));
                files.put(itemModel, JsonWriter.write(Map.of("parent", namespace + ":block/" + path)));
            }
            case "pressure_plate" -> {
                files.put(models + ".json", JsonWriter.write(model("minecraft:block/pressure_plate_up",
                        Map.of("texture", texture))));
                files.put(models + "_down.json", JsonWriter.write(model("minecraft:block/pressure_plate_down",
                        Map.of("texture", texture))));
                Map<String, Object> variants = new LinkedHashMap<>();
                variants.put("powered=false", Map.of("model", namespace + ":block/" + path + "_down"));
                variants.put("powered=true", Map.of("model", namespace + ":block/" + path));
                files.put(states, JsonWriter.write(Map.of("variants", variants)));
                files.put(itemModel, JsonWriter.write(Map.of("parent", namespace + ":block/" + path)));
            }
            case "stairs" -> {
                files.put(states, template("stairs", java.util.Map.of(
                        "__STAIRS__", namespace + ":block/" + path,
                        "__INNER__", namespace + ":block/" + path + "_inner",
                        "__OUTER__", namespace + ":block/" + path + "_outer")));
                files.put(models + ".json", JsonWriter.write(model("minecraft:block/stairs",
                        com.uniyaml.core.JsonObjects.object("bottom", texture, "top", texture, "side", texture))));
                files.put(models + "_inner.json", JsonWriter.write(model("minecraft:block/inner_stairs",
                        com.uniyaml.core.JsonObjects.object("bottom", texture, "top", texture, "side", texture))));
                files.put(models + "_outer.json", JsonWriter.write(model("minecraft:block/outer_stairs",
                        com.uniyaml.core.JsonObjects.object("bottom", texture, "top", texture, "side", texture))));
                files.put(itemModel, JsonWriter.write(Map.of("parent", namespace + ":block/" + path)));
            }
            case "fence" -> {
                files.put(states, template("fence", java.util.Map.of(
                        "__POST__", namespace + ":block/" + path + "_post",
                        "__SIDE__", namespace + ":block/" + path + "_side")));
                files.put(models + "_post.json", JsonWriter.write(model("minecraft:block/fence_post",
                        Map.of("texture", texture))));
                files.put(models + "_side.json", JsonWriter.write(model("minecraft:block/fence_side",
                        Map.of("texture", texture))));
                files.put(models + "_inventory.json", JsonWriter.write(model(
                        "minecraft:block/fence_inventory", Map.of("texture", texture))));
                files.put(itemModel, JsonWriter.write(Map.of("parent",
                        namespace + ":block/" + path + "_inventory")));
            }
            case "wall" -> {
                files.put(states, template("wall", java.util.Map.of(
                        "__POST__", namespace + ":block/" + path + "_post",
                        "__SIDE__", namespace + ":block/" + path + "_side",
                        "__SIDE_TALL__", namespace + ":block/" + path + "_side_tall")));
                files.put(models + "_post.json", JsonWriter.write(model("minecraft:block/wall_post",
                        Map.of("texture", texture))));
                files.put(models + "_side.json", JsonWriter.write(model("minecraft:block/wall_side",
                        Map.of("texture", texture))));
                files.put(models + "_side_tall.json", JsonWriter.write(model(
                        "minecraft:block/wall_side_tall", Map.of("texture", texture))));
                files.put(models + "_inventory.json", JsonWriter.write(model(
                        "minecraft:block/wall_inventory", Map.of("texture", texture))));
                files.put(itemModel, JsonWriter.write(Map.of("parent",
                        namespace + ":block/" + path + "_inventory")));
            }
            case "button" -> {
                files.put(states, template("button", java.util.Map.of(
                        "__BUTTON__", namespace + ":block/" + path,
                        "__BUTTON_PRESSED__", namespace + ":block/" + path + "_pressed")));
                files.put(models + ".json", JsonWriter.write(model("minecraft:block/button",
                        Map.of("texture", texture))));
                files.put(models + "_pressed.json", JsonWriter.write(model(
                        "minecraft:block/button_pressed", Map.of("texture", texture))));
                files.put(models + "_inventory.json", JsonWriter.write(model(
                        "minecraft:block/button_inventory", Map.of("texture", texture))));
                files.put(itemModel, JsonWriter.write(Map.of("parent",
                        namespace + ":block/" + path + "_inventory")));
            }
            default -> {
                files.put(states, JsonWriter.write(blockState(modelRef)));
                files.put(models + ".json", JsonWriter.write(blockModel(block)));
                files.put(itemModel, JsonWriter.write(Map.of("parent", modelRef)));
            }
        }
    }

    /** 读取内嵌的官方变体表模板并替换模型占位符。 */
    private static String template(String type, Map<String, String> replacements) {
        try (var stream = ContentCollector.class.getResourceAsStream(
                "/uniyaml-templates/blockstates/" + type + ".json")) {
            if (stream == null) {
                // 开发期（离线 CLI / 测试）资源还没拷到 classpath，退回源码目录读
                java.nio.file.Path fallback = java.nio.file.Path.of(
                        "src/main/resources/uniyaml-templates/blockstates/" + type + ".json");
                if (java.nio.file.Files.isRegularFile(fallback)) {
                    String text = java.nio.file.Files.readString(fallback);
                    for (var entry : replacements.entrySet()) {
                        text = text.replace(entry.getKey(), entry.getValue());
                    }
                    return text;
                }
                return "{\"variants\":{}}";
            }
            String text = new String(stream.readAllBytes(),
                    java.nio.charset.StandardCharsets.UTF_8);
            for (var entry : replacements.entrySet()) {
                text = text.replace(entry.getKey(), entry.getValue());
            }
            return text;
        } catch (Exception e) {
            return "{\"variants\":{}}";
        }
    }
    private static Map<String, Object> model(String parent, Map<String, ?> textures) {
        Map<String, Object> model = new LinkedHashMap<>();
        model.put("parent", parent);
        model.put("textures", textures);
        return model;
    }
    /** 解析物品的 `attributes`（映射到 1.21 的 attribute_modifiers 组件）。 */
    private static List<AttrMod> parseAttributes(YamlMap body, List<Diagnostic> diagnostics) {
        List<AttrMod> result = new ArrayList<>();
        YamlEntry entry = body.entry("attributes").orElse(null);
        if (entry == null) {
            return result;
        }
        if (!(entry.value() instanceof com.uniyaml.core.YamlSeq seq)) {
            diagnostics.add(Diagnostic.error("UY004", entry.value().span(),
                    "`attributes` 期望列表"));
            return result;
        }

        int index = 0;
        for (com.uniyaml.core.YamlNode node : seq.items()) {
            index++;
            if (!(node instanceof YamlMap map)) {
                diagnostics.add(Diagnostic.error("UY004", node.span(),
                        "`attributes` 的第 " + index + " 项期望映射"));
                continue;
            }
            String attribute = stringValue(map, "attribute");
            Double amount = numberValue(map, "amount");
            if (attribute == null || amount == null) {
                diagnostics.add(Diagnostic.error("UY003", map.span(),
                        "第 " + index + " 条属性需要 `attribute` 与 `amount`"));
                continue;
            }
            if (!attribute.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) {
                diagnostics.add(Diagnostic.error("UY021", map.span(),
                        "属性 id `" + attribute + "` 不合法（应为 namespace:path）"));
                continue;
            }
            String operation = stringValue(map, "operation");
            operation = operation == null ? "add_value" : operation;
            if (!AttrMod.OPERATIONS.contains(operation)) {
                diagnostics.add(Diagnostic.error("UY002", map.span(),
                                "`operation: " + operation + "` 不支持")
                        .withHint("可用: " + String.join(", ", AttrMod.OPERATIONS)));
                continue;
            }
            String slot = stringValue(map, "slot");
            slot = slot == null ? "any" : slot;
            if (!AttrMod.SLOTS.contains(slot)) {
                diagnostics.add(Diagnostic.error("UY002", map.span(),
                                "`slot: " + slot + "` 不支持")
                        .withHint("可用: " + String.join(", ", AttrMod.SLOTS)));
                continue;
            }
            result.add(new AttrMod(attribute, amount, operation, slot));
        }
        return result;
    }

    private static String stringValue(YamlMap map, String key) {
        return map.entry(key)
                .filter(entry -> entry.value() instanceof com.uniyaml.core.YamlScalar scalar
                        && scalar.value() instanceof String)
                .map(entry -> (String) ((com.uniyaml.core.YamlScalar) entry.value()).value())
                .orElse(null);
    }

    private static Double numberValue(YamlMap map, String key) {
        return map.entry(key)
                .filter(entry -> entry.value() instanceof com.uniyaml.core.YamlScalar scalar
                        && scalar.value() instanceof Number)
                .map(entry -> ((Number) ((com.uniyaml.core.YamlScalar) entry.value()).value())
                        .doubleValue())
                .orElse(null);
    }

    private static Map<String, Object> blockState(String modelRef) {
        Map<String, Object> variant = new LinkedHashMap<>();
        variant.put("model", modelRef);

        Map<String, Object> variants = new LinkedHashMap<>();
        variants.put("", variant);

        Map<String, Object> state = new LinkedHashMap<>();
        state.put("variants", variants);
        return state;
    }

    private static Map<String, Object> tagJson(List<String> values) {
        // 同一个物品可能被多个文件重复加进同一标签，这里去重并保序
        Set<String> unique = new LinkedHashSet<>(values);
        Map<String, Object> tag = new LinkedHashMap<>();
        tag.put("values", List.copyOf(unique));
        return tag;
    }

    private static String tagFile(String kind, String tagId) {
        int colon = tagId.indexOf(':');
        return "data/" + tagId.substring(0, colon) + "/tags/" + kind + "/"
                + tagId.substring(colon + 1) + ".json";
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

    // ---------------------------------------------------------------- 字段读取

    /** 小工具：统一处理"字段是否存在 / 类型对不对 / 未知字段"，错误带上下文。 */
    private static final class Fields {

        private final YamlMap body;
        private final String context;
        private final Set<String> allowed;
        private final List<Diagnostic> diagnostics;
        private boolean ok = true;

        Fields(YamlMap body, String context, Set<String> allowed, List<Diagnostic> diagnostics) {
            this.body = body;
            this.context = context;
            this.allowed = allowed;
            this.diagnostics = diagnostics;
        }

        boolean ok() {
            return ok;
        }

        void fail(String message) {
            ok = false;
            diagnostics.add(Diagnostic.error("UY024", body.span(), context + message));
        }

        void checkUnknown() {
            for (YamlEntry entry : body.entries()) {
                if (allowed.contains(entry.key())) {
                    continue;
                }
                ok = false;
                StringBuilder hint = new StringBuilder("可用字段: ")
                        .append(String.join(", ", allowed.stream().sorted().toList()));
                Optional<String> suggestion = Suggestions.closest(entry.key(), allowed);
                if (suggestion.isPresent()) {
                    hint.insert(0, "你是不是想写 `" + suggestion.get() + "`？\n");
                }
                diagnostics.add(Diagnostic.error("UY002", entry.keySpan(),
                        context + "没有字段 `" + entry.key() + "`").withHint(hint.toString()));
            }
        }

        Optional<String> string(String name) {
            YamlEntry entry = body.entry(name).orElse(null);
            if (entry == null) {
                return Optional.empty();
            }
            if (entry.value() instanceof YamlScalar scalar && scalar.value() instanceof String text) {
                return Optional.of(text);
            }
            ok = false;
            diagnostics.add(Diagnostic.error("UY004", entry.value().span(),
                    context + "的 `" + name + "` 期望字符串，实际是" + kindOf(entry.value())));
            return Optional.empty();
        }

        Optional<Integer> integer(String name, int min, int max) {
            YamlEntry entry = body.entry(name).orElse(null);
            if (entry == null) {
                return Optional.empty();
            }
            if (entry.value() instanceof YamlScalar scalar
                    && (scalar.value() instanceof Integer || scalar.value() instanceof Long)) {
                int value = ((Number) scalar.value()).intValue();
                if (value < min || value > max) {
                    ok = false;
                    diagnostics.add(Diagnostic.error("UY024", entry.value().span(),
                            context + "的 `" + name + "` 应在 " + min + "~" + max + " 之间，实际 " + value));
                    return Optional.empty();
                }
                return Optional.of(value);
            }
            ok = false;
            diagnostics.add(Diagnostic.error("UY004", entry.value().span(),
                    context + "的 `" + name + "` 期望整数，实际是" + kindOf(entry.value())));
            return Optional.empty();
        }

        Optional<String> enumValue(String name, List<String> values) {
            YamlEntry entry = body.entry(name).orElse(null);
            if (entry == null) {
                return Optional.empty();
            }
            if (entry.value() instanceof YamlScalar scalar && scalar.value() instanceof String text) {
                if (values.contains(text)) {
                    return Optional.of(text);
                }
                ok = false;
                diagnostics.add(Diagnostic.error("UY006", entry.value().span(),
                                context + "的 `" + name + "` 取值 `" + text + "` 不合法")
                        .withHint("可选: " + String.join(", ", values)));
                return Optional.empty();
            }
            ok = false;
            diagnostics.add(Diagnostic.error("UY004", entry.value().span(),
                    context + "的 `" + name + "` 期望字符串，实际是" + kindOf(entry.value())));
            return Optional.empty();
        }

        Optional<Float> decimal(String name, float min, float max) {
            YamlEntry entry = body.entry(name).orElse(null);
            if (entry == null) {
                return Optional.empty();
            }
            if (entry.value() instanceof YamlScalar scalar && scalar.value() instanceof Number number) {
                float value = number.floatValue();
                if (value < min || value > max) {
                    ok = false;
                    diagnostics.add(Diagnostic.error("UY024", entry.value().span(),
                            context + "的 `" + name + "` 应在 " + min + "~" + max + " 之间，实际 " + value));
                    return Optional.empty();
                }
                return Optional.of(value);
            }
            ok = false;
            diagnostics.add(Diagnostic.error("UY004", entry.value().span(),
                    context + "的 `" + name + "` 期望小数，实际是" + kindOf(entry.value())));
            return Optional.empty();
        }

        Optional<Boolean> bool(String name) {
            YamlEntry entry = body.entry(name).orElse(null);
            if (entry == null) {
                return Optional.empty();
            }
            if (entry.value() instanceof YamlScalar scalar && scalar.value() instanceof Boolean value) {
                return Optional.of(value);
            }
            ok = false;
            diagnostics.add(Diagnostic.error("UY004", entry.value().span(),
                    context + "的 `" + name + "` 期望布尔值，实际是" + kindOf(entry.value())));
            return Optional.empty();
        }

        /** 食物属性：nutrition 必填，其余可选。 */
        FoodDef food(String name) {
            YamlEntry entry = body.entry(name).orElse(null);
            if (entry == null) {
                return null;
            }
            if (!(entry.value() instanceof YamlMap map)) {
                ok = false;
                diagnostics.add(Diagnostic.error("UY004", entry.value().span(),
                        context + "的 `" + name + "` 期望映射（nutrition/saturation/always_edible/fast），实际是"
                                + kindOf(entry.value())));
                return null;
            }

            Integer nutrition = null;
            float saturation = 0.3f;
            boolean alwaysEdible = false;
            boolean fast = false;
            boolean good = true;
            Set<String> allowed = Set.of("nutrition", "saturation", "always_edible", "fast");

            for (YamlEntry item : map.entries()) {
                if (!allowed.contains(item.key())) {
                    ok = false;
                    good = false;
                    diagnostics.add(Diagnostic.error("UY002", item.keySpan(),
                                    context + "的 `" + name + "` 没有字段 `" + item.key() + "`")
                            .withHint("可用字段: always_edible, fast, nutrition, saturation"));
                    continue;
                }
                if (!(item.value() instanceof YamlScalar scalar)) {
                    ok = false;
                    good = false;
                    diagnostics.add(Diagnostic.error("UY004", item.value().span(),
                            context + "的 `" + name + "." + item.key() + "` 期望标量"));
                    continue;
                }
                Object value = scalar.value();
                switch (item.key()) {
                    case "nutrition" -> {
                        if (value instanceof Number number && number.intValue() >= 0 && number.intValue() <= 20) {
                            nutrition = number.intValue();
                        } else {
                            ok = false;
                            good = false;
                            diagnostics.add(Diagnostic.error("UY024", item.value().span(),
                                    context + "的 `" + name + ".nutrition` 应是 0~20 的整数"));
                        }
                    }
                    case "saturation" -> {
                        if (value instanceof Number number && number.floatValue() >= 0
                                && number.floatValue() <= 10) {
                            saturation = number.floatValue();
                        } else {
                            ok = false;
                            good = false;
                            diagnostics.add(Diagnostic.error("UY024", item.value().span(),
                                    context + "的 `" + name + ".saturation` 应是 0~10 的小数"));
                        }
                    }
                    case "always_edible" -> {
                        if (value instanceof Boolean flag) {
                            alwaysEdible = flag;
                        } else {
                            ok = false;
                            good = false;
                            diagnostics.add(Diagnostic.error("UY004", item.value().span(),
                                    context + "的 `" + name + ".always_edible` 期望布尔值"));
                        }
                    }
                    case "fast" -> {
                        if (value instanceof Boolean flag) {
                            fast = flag;
                        } else {
                            ok = false;
                            good = false;
                            diagnostics.add(Diagnostic.error("UY004", item.value().span(),
                                    context + "的 `" + name + ".fast` 期望布尔值"));
                        }
                    }
                    default -> {
                    }
                }
            }

            if (nutrition == null && good) {
                ok = false;
                good = false;
                diagnostics.add(Diagnostic.error("UY003", map.span(),
                        context + "的 `" + name + "` 缺少必填字段 `nutrition`"));
            }
            return good ? new FoodDef(nutrition, saturation, alwaysEdible, fast) : null;
        }

        Map<String, String> stringMap(String name) {
            YamlEntry entry = body.entry(name).orElse(null);
            if (entry == null) {
                return Map.of();
            }
            if (!(entry.value() instanceof YamlMap map)) {
                ok = false;
                diagnostics.add(Diagnostic.error("UY004", entry.value().span(),
                        context + "的 `" + name + "` 期望映射（语言代码 -> 文本），实际是" + kindOf(entry.value())));
                return Map.of();
            }
            Map<String, String> result = new LinkedHashMap<>();
            for (YamlEntry item : map.entries()) {
                if (item.value() instanceof YamlScalar scalar && scalar.value() instanceof String text) {
                    result.put(item.key(), text);
                } else {
                    ok = false;
                    diagnostics.add(Diagnostic.error("UY004", item.value().span(),
                            context + "的 `" + name + "." + item.key() + "` 期望字符串"));
                }
            }
            return result;
        }

        List<String> stringList(String name) {
            YamlEntry entry = body.entry(name).orElse(null);
            if (entry == null) {
                return List.of();
            }
            if (!(entry.value() instanceof YamlSeq seq)) {
                ok = false;
                diagnostics.add(Diagnostic.error("UY004", entry.value().span(),
                        context + "的 `" + name + "` 期望列表，实际是" + kindOf(entry.value())));
                return List.of();
            }
            List<String> result = new ArrayList<>();
            for (YamlNode item : seq.items()) {
                if (item instanceof YamlScalar scalar && scalar.value() instanceof String text) {
                    if (!ID.matcher(text).matches()) {
                        ok = false;
                        diagnostics.add(Diagnostic.error("UY024", item.span(),
                                context + "的 `" + name + "` 里 `" + text + "` 不是合法 id")
                                .withHint("格式为 namespace:path"));
                        continue;
                    }
                    result.add(text);
                } else {
                    ok = false;
                    diagnostics.add(Diagnostic.error("UY004", item.span(),
                            context + "的 `" + name + "` 里每一项都应是字符串"));
                }
            }
            return List.copyOf(result);
        }
    }
}
