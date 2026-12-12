package com.uniyaml.lsp;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.uniyaml.core.Directive;
import com.uniyaml.core.DirectiveRegistry;
import com.uniyaml.core.Phase;
import com.uniyaml.core.SourceFile;
import com.uniyaml.core.SourceSpan;
import com.uniyaml.core.YamlEntry;
import com.uniyaml.core.YamlMap;
import com.uniyaml.core.YamlNode;
import com.uniyaml.core.YamlReader;
import com.uniyaml.core.YamlScalar;
import com.uniyaml.core.YamlSeq;
import com.uniyaml.core.contract.ContractLibrary;
import com.uniyaml.core.recipe.RecipeField;
import com.uniyaml.core.recipe.RecipeSchemas;
import com.uniyaml.core.recipe.RecipeType;
import com.uniyaml.core.registry.ItemNames;
import com.uniyaml.core.registry.RegistrySnapshot;
import com.uniyaml.core.template.TemplateStore;

/** Completion, hover, definitions, symbols and quick fixes. */
public final class LspFeatures {

    private LspFeatures() {
    }

    public record Doc(String uri, Path path, String text) {
        public List<String> lines() {
            return List.of(text.split("\n", -1));
        }
    }


    private static List<Object> flowValueItems(String key, String line, int character) {
        if (key == null || key.isEmpty()) {
            return null;
        }
        String token = inlineValue(line, key, character);
        boolean quoted = token.startsWith("\"") || token.startsWith("'");
        String bare = token.replaceAll("^[\"']", "");
        return switch (key) {
            case "item", "id", "ingredient", "result", "ingredients", "results" -> itemItems(bare);
            case "tag" -> tagItems(bare.startsWith("#") ? bare.substring(1) : bare,
                    bare.startsWith("#"), quoted);
            case "fluid" -> fluidItems(bare);
            default -> null;
        };
    }

    private static String inlineValue(String line, String key, int character) {
        int limit = Math.min(character, line.length());
        int colon = line.lastIndexOf(key + ":", limit);
        if (colon < 0) {
            return "";
        }
        String rest = line.substring(colon + key.length() + 1, limit).trim();
        if (rest.startsWith("\"") || rest.startsWith("'")) {
            rest = rest.substring(1);
        }
        if (rest.endsWith("\"") || rest.endsWith("'")) {
            rest = rest.substring(0, rest.length() - 1);
        }
        return rest;
    }

    public static List<Object> completion(Doc doc, int line, int character, Path workspaceRoot) {
        List<String> lines = doc.lines();
        String current = line < lines.size() ? lines.get(line) : "";
        String prefix = current.substring(0, Math.min(character, current.length()));

        CompletionContext.Ctx ctx = CompletionContext.resolve(doc, line, character);

        List<Object> composition = compositionItems(doc, prefix);
        if (composition != null) {
            return composition;
        }

        if (ctx.in("datapack")) {
            DatapackContext datapack = datapackContext(lines, line);
            if (datapack != null) {
                List<Object> datapackItems = datapackItems(datapack, lines, line, prefix);
                if (datapackItems != null) {
                    return datapackItems;
                }
            }
            List<Object> universe = universeReferenceItems(prefix);
            if (universe != null) {
                return universe;
            }
            List<Object> assets = assetReferenceItems(prefix);
            if (assets != null) {
                return assets;
            }
            List<Object> loot = lootItems(lines, line, prefix);
            return loot != null ? loot : List.of();
        }

        if (ctx.flow() && ctx.slot() == CompletionContext.Slot.VALUE) {
            List<Object> inline = flowValueItems(ctx.key(), current, character);
            if (inline != null) {
                return inline;
            }
        }

        // `type:` only offers recipe types inside a recipe body.
        if (ctx.slot() == CompletionContext.Slot.VALUE && "type".equals(ctx.key())
                && ctx.in("recipes")) {
            return typeItems();
        }
        if (ctx.slot() == CompletionContext.Slot.KEY && "recipes".equals(ctx.directive())
                && ctx.path().size() == 1 && current.trim().isEmpty()) {
            return recipeBodyTemplates(2, nextRecipeId(lines));
        }

        
        List<Object> onItems = onCompletion(ctx, lines, line, prefix);
        if (onItems != null) {
            return onItems;
        }
        List<Object> tagCtxItems = tagsCompletion(ctx, lines, line, prefix);
        if (tagCtxItems != null) {
            return tagCtxItems;
        }
        List<Object> lootCtxItems = lootCompletion(ctx, lines, line, prefix);
        if (lootCtxItems != null) {
            return lootCtxItems;
        }
        List<Object> patchCtxItems = patchCompletion(ctx, prefix);
        if (patchCtxItems != null) {
            return patchCtxItems;
        }
        List<Object> scalarPatchItems = scalarPatchCompletion(ctx, prefix);
        if (scalarPatchItems != null) {
            return scalarPatchItems;
        }
        List<Object> contentCtxItems = contentCompletion(ctx, prefix, current);
        if (contentCtxItems != null) {
            return contentCtxItems;
        }
        List<Object> advancementCtxItems = advancementCompletion(ctx, prefix, current);
        if (advancementCtxItems != null) {
            return advancementCtxItems;
        }
        List<Object> worldgenCtxItems = worldgenCompletion(ctx, prefix, current);
        if (worldgenCtxItems != null) {
            return worldgenCtxItems;
        }
        List<Object> structureCtxItems = structuresCompletion(ctx, prefix, current);
        if (structureCtxItems != null) {
            return structureCtxItems;
        }
        List<Object> assertCtxItems = assertCompletion(ctx, prefix);
        if (assertCtxItems != null) {
            return assertCtxItems;
        }
        List<Object> generateCtxItems = generateCompletion(ctx, prefix, current);
        if (generateCtxItems != null) {
            return generateCtxItems;
        }
        List<Object> whenCtxItems = whenCompletion(ctx, lines, line, prefix);
        if (whenCtxItems != null) {
            return whenCtxItems;
        }
        List<Object> removeCtxItems = recipeRemoveCompletion(ctx, prefix, current);
        if (removeCtxItems != null) {
            return removeCtxItems;
        }
        List<Object> directiveFieldItems = directiveFieldsCompletion(ctx, prefix, current);
        if (directiveFieldItems != null) {
            return directiveFieldItems;
        }
        if (current.contains("template:")) {
            return templateItems(doc, workspaceRoot);
        }

        DatapackContext datapack = datapackContext(lines, line);
        if (datapack != null) {
            List<Object> datapackItems = datapackItems(datapack, lines, line, prefix);
            if (datapackItems != null) {
                return datapackItems;
            }
        }

        List<Object> universe = universeReferenceItems(prefix);
        if (universe != null) {
            return universe;
        }
        List<Object> assets = assetReferenceItems(prefix);
        if (assets != null) {
            return assets;
        }
        List<Object> loot = lootItems(lines, line, prefix);
        if (loot != null) {
            return loot;
        }

        // Recipe ingredient/result values in block lists and flow lists: `- id: x`,
        // `- item: x`, `ingredients: [x]`, `results: [{id: x}]`.
        if (ctx.slot() == CompletionContext.Slot.VALUE) {
            String recipeKey = ctx.key() == null ? "" : ctx.key();
            boolean valueSlot = switch (recipeKey) {
                case "id", "item", "ingredient", "result", "ingredients", "results" -> true;
                default -> false;
            };
            // Flow sequences resolve to the list itself, with `*` as the slot key.
            if ("*".equals(recipeKey)
                    && ("ingredients".equals(ctx.parentKey()) || "results".equals(ctx.parentKey()))) {
                String token = inlineValue(current, ctx.parentKey(), character)
                        .replace("[", "").replace("]", "").trim();
                return itemItems(token);
            }
            if (valueSlot && (ctx.in("recipes") || ctx.path().contains("results")
                    || ctx.path().contains("ingredients"))) {
                return itemItems(inlineValue(current, recipeKey, character));
            }
        }

        List<Object> keyItems = elementKeyItems(lines, line, prefix);
        if (keyItems != null) {
            return keyItems;
        }

        Slot slot = slotAt(lines, line, prefix);
        if (slot != null) {
            return switch (slot.kind()) {
                case ITEM -> itemItems(slot.token());
                case TAG -> tagItems(slot.token(), slot.withHash(), slot.quoted());
                case FLUID -> fluidItems(slot.token());
            };
        }

        List<Object> listKeys = listItemKeys(lines, line, prefix);
        if (listKeys != null) {
            return listKeys;
        }

        List<Object> recipeContext = recipeContextItems(lines, line, prefix);
        if (recipeContext != null) {
            return recipeContext;
        }
        if (indentOf(lines.get(line)).length() == 0 && prefix.trim().isEmpty()) {
            return directiveItems(lines);
        }

        int typeIndex = enclosingTypeIndex(lines, line);
        if (typeIndex >= 0) {
            String type = valueOf(lines.get(typeIndex), "type");
            List<Object> fields = fieldItems(lines, typeIndex, type);
            Object skeleton = skeletonItem(type, indentOf(lines.get(typeIndex)).length(), currentWord(prefix));
            if (skeleton != null) {
                fields.add(0, skeleton);
            }
            if (prefix.trim().isEmpty()) {
                int recipesAt = recipesIndex(lines, line);
                int idIndent = recipesAt >= 0
                        ? indentOf(lines.get(recipesAt)).length() + 2
                        : Math.max(0, indentOf(lines.get(typeIndex)).length() - 2);
                List<Object> options = newRecipeTemplateItems(lines, idIndent);
                options.addAll(fields);
                options.add(conditionsItem(indentOf(lines.get(typeIndex)).length()));
                return options;
            }
            if (!fields.isEmpty()) {
                return fields;
            }
        }

        int recipesIndex = recipesIndex(lines, line);
        if (recipesIndex >= 0) {
            int recipesIndent = indentOf(lines.get(recipesIndex)).length();
            int lineIndent = indentOf(lines.get(line)).length();
            if (lineIndent == recipesIndent + 2) {
                return recipeBodyTemplates(recipesIndent + 2, nextRecipeId(lines));
            }
            if (lineIndent > recipesIndent + 2) {
                return typeItems();
            }
        }

        if (indentOf(lines.get(line)).length() == 0) {
            return directiveItems(lines);
        }
        return List.of();
    }


    private record RecipeTemplate(String type, String display, List<String> fields) {
    }

    private static final List<RecipeTemplate> TEMPLATES = List.of(
            new RecipeTemplate("create:crushing", "Create 粉碎", List.of(
                    "ingredients:",
                    "  - item: ${2:minecraft:cobblestone}",
                    "results:",
                    "  - id: ${3:minecraft:gravel}",
                    "    count: ${4:2}",
                    "processing_time: ${5:250}")),
            new RecipeTemplate("create:milling", "Create 研磨", List.of(
                    "ingredients:",
                    "  - item: ${2:minecraft:cobblestone}",
                    "results:",
                    "  - id: ${3:minecraft:gravel}",
                    "processing_time: ${4:250}")),
            new RecipeTemplate("create:pressing", "Create 压板", List.of(
                    "ingredients:",
                    "  - item: ${2:minecraft:iron_ingot}",
                    "results:",
                    "  - id: ${3:create:iron_sheet}")),
            new RecipeTemplate("create:mixing", "Create 混合", List.of(
                    "ingredients:",
                    "  - item: ${2:minecraft:water_bucket}",
                    "  - item: ${3:minecraft:sugar}",
                    "results:",
                    "  - id: ${4:minecraft:potion}")),
            new RecipeTemplate("minecraft:crafting_shapeless", "原版无序合成", List.of(
                    "ingredients:",
                    "  - minecraft:${2:stone}",
                    "result: {id: ${3:minecraft:stick}, count: ${4:1}}")),
            new RecipeTemplate("minecraft:crafting_shaped", "原版有序合成（九宫格）", List.of(
                    "grid: |",
                    "  ${2:XXX}",
                    "  ${3:XXX}",
                    "  ${4:XXX}",
                    "key:",
                    "  X: ${5:minecraft:stone}",
                    "result: {id: ${6:minecraft:stone_bricks}, count: ${7:4}}")),
            new RecipeTemplate("minecraft:smelting", "原版熔炼", List.of(
                    "ingredient: {item: ${2:minecraft:iron_ore}}",
                    "result: {id: ${3:minecraft:iron_ingot}}",
                    "experience: ${4:0.1}",
                    "cookingtime: ${5:200}")));

    private static List<Object> fullRecipeTemplates() {
        List<Object> items = new ArrayList<>();
        int order = 0;
        for (RecipeTemplate template : TEMPLATES) {
            if (!templateUsable(template.type())) {
                continue;
            }
            String body = templateBody(template, 2);
            String text = "recipes:\n" + body;
            items.add(replaceLine(documented(filtered(snippet(template.type(),
                            L10n.tr("配方模板 · 含 recipes:", "Recipe template · uses recipes:"), text, "0" + order++),
                    template.type() + " " + LspText.templateDisplay(template.display())), templateDocumentation(template))));
        }
        for (String type : generatedTypes()) {
            String body = generatedBody(type, 2);
            if (body == null) {
                continue;
            }
            items.add(replaceLine(documented(filtered(snippet(type,
                            L10n.tr("配方模板 · 已验证示例", "Recipe template · verified example"), "recipes:\n" + body, "1" + order++), type),
                    generatedDocumentation(type))));
        }
        return items;
    }

    private static List<Object> recipeBodyTemplates(int indent, String fullId) {
        List<Object> items = new ArrayList<>();
        int order = 0;
        for (RecipeTemplate template : TEMPLATES) {
            if (!templateUsable(template.type())) {
                continue;
            }
            items.add(replaceLine(documented(filtered(snippet(template.type(),
                            L10n.tr("配方模板 · ", "Recipe template · ") + LspText.templateDisplay(template.display()), templateBodyWithId(template, indent, fullId),
                    "0" + order++), template.type() + " " + LspText.templateDisplay(template.display())),
                    templateDocumentation(template))));
        }
        for (String type : generatedTypes()) {
            String body = generatedBodyWithId(type, indent, fullId, 2);
            if (body == null) {
                continue;
            }
            items.add(replaceLine(documented(filtered(snippet(type,
                            L10n.tr("配方模板 · 已验证示例", "Recipe template · verified example"), body, "1" + order++), type),
                    generatedDocumentation(type))));
        }
        return items;
    }

    private static boolean templateUsable(String type) {
        if (RecipeSchemas.get(type).known()) {
            return true;
        }
        return ContractLibrary.INSTANCE.get(type)
                .map(ContractLibrary.Entry::verified)
                .orElse(false);
    }

    private static List<String> generatedTypes() {
        Set<String> types = new LinkedHashSet<>();
        for (ContractLibrary.Entry entry : ContractLibrary.INSTANCE.all().values()) {
            if (entry.verified()) {
                types.add(entry.typeId());
            }
        }
        for (RecipeType type : RecipeSchemas.all()) {
            types.add(type.id());
        }
        for (RecipeTemplate template : TEMPLATES) {
            types.remove(template.type());
        }
        return new ArrayList<>(types);
    }

    private static String generatedBody(String type, int indent) {
        return generatedBodyWithId(type, indent, "uniyaml:${1:new_recipe}", 2);
    }

    private static String generatedBodyWithId(String type, int indent, String fullId, int startTab) {
        String pad = " ".repeat(Math.max(0, indent));
        List<String> fields = com.uniyaml.core.recipe.RecipeTemplateGenerator
                .bodyLines(type, pad + "  ", true, startTab);
        if (fields == null || fields.isEmpty()) {
            return null;
        }
        StringBuilder text = new StringBuilder();
        text.append(pad).append(fullId).append(":\n");
        text.append(pad).append("  type: ").append(type).append('\n');
        for (String line : fields) {
            text.append(line).append('\n');
        }
        text.setLength(text.length() - 1);
        return text.toString();
    }

    private static Object skeletonItem(String type, int indent, String filter) {
        if (type == null || type.isBlank()) {
            return null;
        }
        for (RecipeTemplate template : TEMPLATES) {
            if (template.type().equals(type) && templateUsable(type)) {
                StringBuilder text = new StringBuilder();
                for (String line : template.fields()) {
                    if (text.length() > 0) {
                        text.append('\n');
                    }
                    text.append(" ".repeat(indent)).append(line);
                }
        return filtered(snippet(L10n.tr("生成字段", "Generate fields"), L10n.tr("配方模板 · ", "Recipe template · ") + LspText.templateDisplay(template.display()),
                        text.toString(), "0skeleton"), filter);
            }
        }
        List<String> generated = com.uniyaml.core.recipe.RecipeTemplateGenerator
                .bodyLines(type, " ".repeat(indent), true);
        if (generated != null && !generated.isEmpty()) {
            return filtered(snippet(L10n.tr("生成字段", "Generate fields"), L10n.tr("配方类型 · ", "Recipe type · ") + type, String.join("\n", generated), "0skeleton"), filter);
        }
        List<String> names = new ArrayList<>();
        RecipeSchemas.all().stream().filter(candidate -> candidate.id().equals(type)).findFirst()
                .ifPresent(candidate -> candidate.fields().stream()
                        .filter(RecipeField::required)
                        .forEach(field -> names.add(field.name())));
        if (names.isEmpty()) {
            ContractLibrary.INSTANCE.get(type).ifPresent(contract -> contract.fields().stream()
                    .filter(field -> field.required())
                    .forEach(field -> names.add(field.name())));
        }
        if (names.isEmpty()) {
            return null;
        }
        StringBuilder text = new StringBuilder();
        int index = 1;
        for (String name : names) {
            if (text.length() > 0) {
                text.append('\n');
            }
            text.append(" ".repeat(indent)).append(name).append(": ${").append(index++).append(":value}");
        }
        return filtered(snippet(L10n.tr("生成字段", "Generate fields"), L10n.tr("配方类型 · ", "Recipe type · ") + type, text.toString(), "0skeleton"), filter);
    }

    private static String templateBody(RecipeTemplate template, int indent) {
        return templateBodyWithId(template, indent, "uniyaml:${1:new_recipe}");
    }

    private static String templateBodyWithId(RecipeTemplate template, int indent, String fullId) {
        String pad = " ".repeat(Math.max(0, indent));
        StringBuilder text = new StringBuilder();
        text.append(pad).append(fullId).append(":\n");
        text.append(pad).append("  type: ").append(template.type()).append('\n');
        for (String line : template.fields()) {
            text.append(pad).append("  ").append(line).append('\n');
        }
        if (text.charAt(text.length() - 1) == '\n') {
            text.setLength(text.length() - 1);
        }
        return text.toString();
    }

    private static Object snippet(String label, String detail, String insertText, String sortText) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("label", label);
        item.put("kind", 15);
        item.put("detail", LspText.detail(detail));
        item.put("sortText", sortText);
        item.put("insertTextFormat", 2);
        item.put("insertText", insertText);
        return item;
    }

    private static String currentWord(String prefix) {
        String text = prefix == null ? "" : prefix.trim();
        int space = text.lastIndexOf(' ');
        return space < 0 ? text : text.substring(space + 1);
    }

    @SuppressWarnings("unchecked")
    private static Object filtered(Object item, String filter) {
        if (item instanceof Map<?, ?> map) {
            ((Map<String, Object>) map).put("filterText", filter == null ? "" : filter);
        }
        return item;
    }

    @SuppressWarnings("unchecked")
    private static Object replaceLine(Object item) {
        if (item instanceof Map<?, ?> map) {
            ((Map<String, Object>) map).put("yamlReplaceLine", true);
        }
        return item;
    }

    @SuppressWarnings("unchecked")
    private static Object documented(Object item, String markdown) {
        if (item instanceof Map<?, ?> map) {
            ((Map<String, Object>) map).put("documentation",
                    Map.of("kind", "markdown", "value", markdown));
        }
        return item;
    }

    private static String templateDocumentation(RecipeTemplate template) {
        StringBuilder text = new StringBuilder();
        text.append("**").append(template.type()).append("**\n\n");
        text.append(L10n.tr("| 项 | 值 |\n| --- | --- |\n", "| Field | Value |\n| --- | --- |\n"));
        text.append(L10n.tr("| 名称 | ", "| Name | ")).append(LspText.templateDisplay(template.display())).append(" |\n");
        RecipeType builtin = RecipeSchemas.get(template.type());
        List<String> names = new ArrayList<>();
        List<String> required = new ArrayList<>();
        if (builtin.known()) {
            for (RecipeField field : builtin.fields()) {
                names.add(field.name());
                if (field.required()) {
                    required.add(field.name());
                }
            }
        } else {
            ContractLibrary.Entry contract = ContractLibrary.INSTANCE
                    .get(template.type()).orElse(null);
            if (contract != null) {
                for (ContractLibrary.Field field : contract.fields()) {
                    names.add(field.name());
                    if (field.required()) {
                        required.add(field.name());
                    }
                }
            }
        }
        text.append(L10n.tr("| 字段 | ", "| Fields | ")).append(String.join(", ", names)).append(" |\n");
        text.append(L10n.tr("| 必填 | ", "| Required | ")).append(required.isEmpty() ? L10n.tr("无", "none")
                : String.join(", ", required)).append(" |\n");
        String sample = com.uniyaml.core.recipe.RecipeTemplateGenerator
                .sampleId(template.type());
        if (sample != null) {
        text.append(L10n.tr("| 实例 | `", "| Example | `")).append(sample).append("` |\n");
        }
        text.append("\n```yaml\nrecipes:\n  uniyaml:new_recipe:\n    type: ")
                .append(template.type()).append('\n');
        for (String line : template.fields()) {
            text.append("    ").append(stripPlaceholders(line)).append('\n');
        }
        text.append("```");
        if (builtin.known()) {
            text.append(L10n.tr("\n\n字段说明：\n", "\n\nField docs:\n"));
            for (RecipeField field : builtin.fields()) {
                text.append("- `").append(field.name()).append("`：")
                        .append(field.doc().isBlank() ? field.kind().label() : field.doc())
                        .append('\n');
            }
        }
        return withSampleLinks(template.type(), text.toString());
    }

    private static String generatedDocumentation(String type) {
        return withSampleLinks(type,
                com.uniyaml.core.recipe.RecipeTemplateGenerator.documentation(type));
    }

    private static String withSampleLinks(String type, String text) {
        String sample = com.uniyaml.core.recipe.RecipeTemplateGenerator.sampleId(type);
        if (sample == null) {
            return text;
        }
        String args = encodeArgs(sample);
        return text + "\n\n" + L10n.tr("[查看实例](command:uniyaml.showRecipeJson?", "[View example](command:uniyaml.showRecipeJson?") + args
                + ") · " + L10n.tr("[替换为当前示例](command:uniyaml.replaceWithExample?", "[Replace with example](command:uniyaml.replaceWithExample?") + args + ")";
    }

    private static String encodeArgs(String recipeId) {
        String json = "[\"" + recipeId.replace("\\", "\\\\").replace("\"", "\\\"") + "\"]";
        return java.net.URLEncoder.encode(json, java.nio.charset.StandardCharsets.UTF_8);
    }

    private static String stripPlaceholders(String text) {
        return text.replaceAll("\\$\\{\\d+:([^}]*)}", "$1");
    }

    private static int recipesIndex(List<String> lines, int line) {
        int currentIndent = contextIndent(lines, line);
        for (int i = Math.min(line, lines.size() - 1); i >= 0; i--) {
            String text = lines.get(i);
            if (indentOf(text).isEmpty()) {
                if (i >= line) {
                    return -1;
                }
                return text.trim().equals("recipes:") ? i : -1;
            }
            if (text.trim().equals("recipes:") && indentOf(text).length() < currentIndent) {
                return i;
            }
            if (!text.trim().isEmpty() && indentOf(text).length() == 0 && !text.trim().startsWith("#")) {
                if (text.trim().equals("recipes:")) {
                    continue;
                }
                return -1;
            }
        }
        return -1;
    }


    private enum SlotKind { ITEM, TAG, FLUID }

    private record Slot(SlotKind kind, String token, boolean withHash, boolean quoted) {
    }

    private static final Pattern ITEM_INLINE =
            Pattern.compile(".*\\b(?:item|ingredient)\\s*:\\s*[\"']?([^\"'\\s{}]*)$");
    private static final Pattern FLUID_INLINE =
            Pattern.compile(".*\\bfluid\\s*:\\s*[\"']?([^\"'\\s{}]*)$");
    private static final Pattern TAG_INLINE =
            Pattern.compile(".*\\btag\\s*:\\s*[\"']?([^\"'\\s{}]*)$");
    private static final Pattern LIST_ITEM =
            Pattern.compile("^\\s*-\\s+[\"']?([^\"'\\s{}]*)$");
    private static final Pattern KEY_SYMBOL =
            Pattern.compile(".*\\bkey\\s*:\\s*\\{[^}]*:\\s*[\"']?([^\"'\\s{}]*)$");
    private static final Pattern RESULT_ID =
            Pattern.compile(".*\\bresult\\s*:\\s*\\{[^}]*\\bid\\s*:\\s*[\"']?([^\"'\\s{}]*)$");
    private static final Pattern SYMBOL_VALUE =
            Pattern.compile("^\\s*[A-Za-z0-9_]+\\s*:\\s*[\"']?([^\"'\\s{}]*)$");

    private static final Map<String, String[]> PINYIN_CACHE = new java.util.HashMap<>();


    private record LootContext(int indent, String section, int sectionLine) {
    }

    private static LootContext lootContext(List<String> lines, int line) {
        int indent = contextIndent(lines, line);
        for (int i = Math.min(line, lines.size() - 1) - 1; i >= 0; i--) {
            String text = lines.get(i);
            if (text.trim().isEmpty() || text.trim().startsWith("#")) {
                continue;
            }
            int lineIndent = indentOf(text).length();
            if (lineIndent == 0 && !text.trim().equals("loot:")) {
                return null;
            }
            if (lineIndent < indent && text.trim().equals("loot:")) {
                for (int j = i + 1; j <= line && j < lines.size(); j++) {
                    String child = lines.get(j);
                    if (child.trim().isEmpty() || child.trim().startsWith("#")) {
                        continue;
                    }
                    int childIndent = indentOf(child).length();
                    if (childIndent <= lineIndent) {
                        break;
                    }
                    if (childIndent == lineIndent + 2) {
                        String key = child.trim();
                        int colon = key.indexOf(':');
                        if (colon > 0) {
                            key = key.substring(0, colon);
                        }
                        return new LootContext(lineIndent, key, j);
                    }
                }
                return new LootContext(lineIndent, "", i);
            }
        }
        return null;
    }

    private static List<Object> lootItems(List<String> lines, int line, String prefix) {
        LootContext context = lootContext(lines, line);
        if (context == null) {
            return null;
        }
        if (!DATAPACK_KEY.matcher(prefix).matches() || prefix.matches(".*:\\s+$")) {
            return null;
        }
        int indent = contextIndent(lines, line);
        String token = prefix.trim().replaceFirst(":$", "");
        boolean childLevel = context.section().isEmpty() || line == context.sectionLine()
                || indent <= context.indent() + 2;
        if (childLevel) {
            return lootTemplates(context.indent() + 2, token);
        }
        if (insideDropsItem(lines, line)) {
            return lootDropFields(token);
        }
        if (context.section().equals("modify")) {
            if (indent == context.indent() + 4) {
                return lootTableIdItems(token);
            }
            return lootKeyItems(List.of("drops", "remove", "replace", "rolls"), token);
        }
        return lootKeyItems(List.of("drops", "table", "type", "random_sequence"), token);
    }

    private static boolean insideDropsItem(List<String> lines, int line) {
        int indent = contextIndent(lines, line);
        int dropsIndent = -1;
        for (int i = line - 1; i >= 0; i--) {
            String text = lines.get(i);
            if (text.trim().isEmpty() || text.trim().startsWith("#")) {
                continue;
            }
            if (indentOf(text).length() < indent && text.trim().equals("drops:")) {
                dropsIndent = indentOf(text).length();
                break;
            }
        }
        if (dropsIndent < 0) {
            return false;
        }
        for (int i = line - 1; i >= 0; i--) {
            String text = lines.get(i);
            if (text.trim().isEmpty()) {
                continue;
            }
            int lineIndent = indentOf(text).length();
            if (lineIndent <= dropsIndent) {
                return false;
            }
            if (lineIndent == dropsIndent + 2 && text.trim().startsWith("- ")) {
                return indent > lineIndent;
            }
        }
        return false;
    }

    private static List<Object> lootTemplates(int idIndent, String token) {
        String pad = " ".repeat(Math.max(0, idIndent));
        List<Object> items = new ArrayList<>();
        addLootTemplate(items, token, "block", L10n.tr("方块掉落", "Block drops"), pad,
                pad + "uniyaml:${1:new_table}:\n"
                        + pad + "  drops:\n"
                        + pad + "    - item: ${2:minecraft:stone}\n"
                        + pad + "      count: ${3:1}");
        addLootTemplate(items, token, "entity", L10n.tr("实体掉落", "Entity drops"), pad,
                pad + "uniyaml:${1:new_table}:\n"
                        + pad + "  type: minecraft:entity\n"
                        + pad + "  drops:\n"
                        + pad + "    - item: ${2:minecraft:rotten_flesh}");
        addLootTemplate(items, token, "chest", L10n.tr("箱子表", "Chest table"), pad,
                pad + "uniyaml:${1:new_table}:\n"
                        + pad + "  table:\n"
                        + pad + "    pools:\n"
                        + pad + "      - rolls: ${2:1}\n"
                        + pad + "        entries:\n"
                        + pad + "          - {type: minecraft:item, name: ${3:minecraft:stone}}");
        addLootTemplate(items, token, "modify", L10n.tr("修改已有表", "Modify an existing table"), pad,
                pad + "modify:\n"
                        + pad + "  minecraft:blocks/${1:stone}:\n"
                        + pad + "    remove: [${2:minecraft:cobblestone}]\n"
                        + pad + "    drops:\n"
                        + pad + "      - item: ${3:minecraft:diamond}");
        return items;
    }

    private static void addLootTemplate(List<Object> items, String token, String key,
                                        String label, String pad, String text) {
        if (!token.isEmpty() && !key.startsWith(token) && !label.contains(token)) {
            return;
        }
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("label", label);
        item.put("kind", 15);
        item.put("detail", L10n.tr("战利品表模板", "Loot table template"));
        item.put("filterText", token.isEmpty() ? key : token);
        item.put("sortText", "0" + items.size());
        item.put("insertTextFormat", 2);
        item.put("insertText", text);
        item.put("yamlReplaceLine", true);
        item.put("documentation", Map.of("kind", "markdown", "value",
                "**" + label + "**\n\n生成一份可编译的战利品表骨架。"));
        items.add(item);
    }

    private static List<Object> lootKeyItems(List<String> keys, String token) {
        List<Object> items = new ArrayList<>();
        for (String key : keys) {
            if (!token.isEmpty() && !key.startsWith(token)) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("label", key + ":");
            item.put("kind", 5);
            item.put("detail", "战利品字段");
            item.put("filterText", token.isEmpty() ? key : token);
            item.put("insertText", key + ":");
            items.add(item);
        }
        return items;
    }

    private static List<Object> lootDropFields(String token) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("item", "物品");
        fields.put("tag", "标签");
        fields.put("count", "数量/范围");
        fields.put("chance", "概率");
        fields.put("weight", "权重");
        fields.put("fortune", "幸运加成");
        fields.put("smelt", "熔炼");
        fields.put("expand", "展开标签");
        fields.put("silk_touch_only", "仅精准采集");
        fields.put("no_silk_touch", "非精准采集");
        fields.put("explosion_decay", "爆炸衰减");
        fields.put("conditions", "条件");
        List<Object> items = new ArrayList<>();
        for (Map.Entry<String, String> entry : fields.entrySet()) {
            if (!token.isEmpty() && !entry.getKey().startsWith(token)) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("label", entry.getKey() + ":");
            item.put("kind", 5);
            item.put("detail", entry.getValue());
            item.put("filterText", token.isEmpty() ? entry.getKey() : token);
            item.put("insertText", entry.getKey() + ":");
            items.add(item);
        }
        return items;
    }

    private static List<Object> lootTableIdItems(String token) {
        if (!com.uniyaml.core.registry.UniverseSnapshot.INSTANCE.loaded()) {
            return List.of();
        }
        List<Object> items = new ArrayList<>();
        for (String id : com.uniyaml.core.registry.UniverseSnapshot.INSTANCE
                .lootTables().keySet()) {
            if (!token.isEmpty() && !id.contains(token)) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("label", id);
            item.put("kind", 12);
            item.put("detail", "战利品表 · 启动快照");
            item.put("filterText", token + " " + id);
            item.put("insertText", id + ":");
            items.add(item);
            if (items.size() >= 60) {
                break;
            }
        }
        return items;
    }


    private static final Pattern UNIVERSE_REF = Pattern.compile(
            "^\\s*(?:-\\s+)?(attribute|enchantment|effect|mob_effect|damage_type|biome|structure"
                    + "|parent|loot_table|table)\\s*:\\s*[\"']?([^\"'\\s{}]*)$");

    private static List<Object> universeReferenceItems(String prefix) {
        if (!com.uniyaml.core.registry.UniverseSnapshot.INSTANCE.loaded()) {
            return null;
        }
        Matcher matcher = UNIVERSE_REF.matcher(prefix);
        if (!matcher.matches()) {
            return null;
        }
        String key = matcher.group(1);
        String token = matcher.group(2).toLowerCase(Locale.ROOT);
        var snapshot = com.uniyaml.core.registry.UniverseSnapshot.INSTANCE;
        String label;
        Set<String> ids;
        switch (key) {
            case "attribute" -> {
                label = "属性";
                ids = snapshot.ids("attribute");
            }
            case "enchantment" -> {
                label = "附魔";
                ids = snapshot.ids("enchantment");
            }
            case "effect", "mob_effect" -> {
                label = "效果";
                ids = snapshot.ids("mob_effect");
            }
            case "damage_type" -> {
                label = "伤害类型";
                ids = snapshot.ids("damage_type");
            }
            case "biome" -> {
                label = "生物群系";
                ids = snapshot.ids("biome");
            }
            case "structure" -> {
                label = "结构";
                ids = snapshot.ids("structure");
            }
            case "parent" -> {
                label = "进度";
                ids = snapshot.ids("advancement");
            }
            default -> {
                label = "战利品表";
                ids = snapshot.lootTables().keySet();
            }
        }
        if (ids == null || ids.isEmpty()) {
            return null;
        }
        List<String> matched = new ArrayList<>();
        for (String id : ids) {
            if (token.isEmpty() || id.toLowerCase(Locale.ROOT).contains(token)) {
                matched.add(id);
            }
        }
        matched.sort((a, b) -> {
            boolean pa = a.toLowerCase(Locale.ROOT).startsWith(token);
            boolean pb = b.toLowerCase(Locale.ROOT).startsWith(token);
            return pa != pb ? (pa ? -1 : 1) : a.compareTo(b);
        });
        List<Object> items = new ArrayList<>();
        for (String id : matched.subList(0, Math.min(60, matched.size()))) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("label", id);
            item.put("kind", 12);
            item.put("detail", label + " · 启动快照");
            item.put("filterText", token + " " + id);
            item.put("insertText", id);
            item.put("documentation", Map.of("kind", "markdown", "value",
                    "**" + id + "**\n\n" + label + "（来自启动时导出的 universe.json）"));
            items.add(item);
        }
        return items;
    }

    private static final Pattern ASSET_REF = Pattern.compile(
            "^\\s*(?:-\\s+)?(texture|model|sound)\\s*:\\s*[\"']?([^\"'\\s{}]*)$");

    private static List<Object> assetReferenceItems(String prefix) {
        if (!com.uniyaml.core.registry.ClientAssetsSnapshot.INSTANCE.loaded()) {
            return null;
        }
        Matcher matcher = ASSET_REF.matcher(prefix);
        if (!matcher.matches()) {
            return null;
        }
        String key = matcher.group(1);
        String token = matcher.group(2).toLowerCase(Locale.ROOT);
        var snapshot = com.uniyaml.core.registry.ClientAssetsSnapshot.INSTANCE;
        String label;
        Set<String> ids;
        switch (key) {
            case "texture" -> {
                label = "纹理";
                ids = snapshot.textures();
            }
            case "model" -> {
                label = "模型";
                ids = snapshot.models();
            }
            default -> {
                label = "声音";
                ids = snapshot.sounds();
            }
        }
        if (ids.isEmpty()) {
            return null;
        }
        List<String> matched = new ArrayList<>();
        for (String id : ids) {
            if (token.isEmpty() || id.toLowerCase(Locale.ROOT).contains(token)) {
                matched.add(id);
            }
        }
        matched.sort((a, b) -> {
            boolean pa = a.toLowerCase(Locale.ROOT).startsWith(token);
            boolean pb = b.toLowerCase(Locale.ROOT).startsWith(token);
            return pa != pb ? (pa ? -1 : 1) : a.compareTo(b);
        });
        List<Object> items = new ArrayList<>();
        for (String id : matched.subList(0, Math.min(60, matched.size()))) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("label", id);
            item.put("kind", 12);
            item.put("detail", label + " · 客户端快照");
            item.put("filterText", token + " " + id);
            item.put("insertText", id);
            items.add(item);
        }
        return items;
    }


    private static List<Object> listItemKeys(List<String> lines, int line, String prefix) {
        if (!DATAPACK_KEY.matcher(prefix).matches() || prefix.matches(".*:\\s+$")) {
            return null;
        }
        int indent = contextIndent(lines, line);
        String field = null;
        int fieldLine = -1;
        int fieldIndent = -1;
        for (int i = Math.min(line, lines.size() - 1) - 1; i >= 0; i--) {
            String text = lines.get(i);
            if (text.trim().isEmpty() || text.trim().startsWith("#")) {
                continue;
            }
            int lineIndent = indentOf(text).length();
            if (lineIndent < indent) {
                String trim = text.trim();
                if (trim.equals("results:") || trim.equals("ingredients:")) {
                    field = trim.substring(0, trim.length() - 1);
                    fieldLine = i;
                    fieldIndent = lineIndent;
                    break;
                }
                if (trim.equals("type:") || lineIndent == 0) {
                    break;
                }
            }
        }
        if (field == null) {
            return null;
        }
        int itemIndent = -1;
        for (int i = fieldLine + 1; i <= line && i < lines.size(); i++) {
            String text = lines.get(i);
            if (text.trim().startsWith("- ") && indentOf(text).length() == fieldIndent + 2) {
                itemIndent = fieldIndent + 2;
            }
        }
        if (itemIndent < 0 || indent <= itemIndent) {
            return null;
        }
        String token = prefix.trim();
        if (token.endsWith(":")) {
            token = token.substring(0, token.length() - 1);
        }
        List<String> keys = field.equals("results")
                ? List.of("id", "count", "chance")
                : List.of("item", "tag", "fluid", "amount", "type");
        List<Object> items = new ArrayList<>();
        for (String key : keys) {
            if (!token.isEmpty() && !key.startsWith(token)) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("label", key + ":");
            item.put("kind", 5);
            item.put("detail", keyDescription(key));
            item.put("filterText", token.isEmpty() ? key : token);
            item.put("insertText", key + ":");
            items.add(item);
        }
        return items;
    }


    private static final Pattern DATAPACK_KEY =
            Pattern.compile("^\\s*[A-Za-z0-9_.-]*:?\\s*$");
    private static final Pattern DATAPACK_VALUE =
            Pattern.compile(".*\\b(?:name|item|id|icon)\\s*:\\s*[\"']?([^\"'\\s{}]*)$");

    private record DatapackContext(int indent, String dir, int pathLine) {
    }

    private static DatapackContext datapackContext(List<String> lines, int line) {
        int indent = contextIndent(lines, line);
        for (int i = Math.min(line, lines.size() - 1) - 1; i >= 0; i--) {
            String text = lines.get(i);
            if (text.trim().isEmpty() || text.trim().startsWith("#")) {
                continue;
            }
            int lineIndent = indentOf(text).length();
            if (lineIndent == 0 && !text.trim().equals("datapack:")) {
                return null;
            }
            if (lineIndent < indent && text.trim().equals("datapack:")) {
                for (int j = i + 1; j <= line && j < lines.size(); j++) {
                    String child = lines.get(j);
                    if (child.trim().isEmpty() || child.trim().startsWith("#")) {
                        continue;
                    }
                    int childIndent = indentOf(child).length();
                    if (childIndent <= lineIndent) {
                        break;
                    }
                    if (childIndent == lineIndent + 2) {
                        String key = child.trim();
                        if (key.equals("namespace:")) {
                            continue;
                        }
                        int colon = key.indexOf(':');
                        if (colon > 0) {
                            key = key.substring(0, colon);
                        }
                        String path = com.uniyaml.core.DatapackSchema.fullPath(key, "uniyaml");
                        return new DatapackContext(lineIndent,
                                com.uniyaml.core.DatapackSchema.directoryOf(path), j);
                    }
                }
                return new DatapackContext(lineIndent, "", i);
            }
        }
        return null;
    }

    private static List<Object> datapackItems(DatapackContext context, List<String> lines,
                                              int line, String prefix) {
        if (!DATAPACK_KEY.matcher(prefix).matches() || prefix.matches(".*:\\s+$")) {
            return null;
        }
        int indent = contextIndent(lines, line);
        String token = prefix.trim();
        if (token.endsWith(":")) {
            token = token.substring(0, token.length() - 1);
        }
        if (line == context.pathLine() || indent <= context.indent() + 2) {
            return datapackPathItems(token);
        }
        if (context.dir().isEmpty()) {
            return null;
        }
        return datapackKeyItems(context.dir(), token);
    }

    private static List<Object> datapackPathItems(String token) {
        List<Object> items = new ArrayList<>();
        for (String dir : com.uniyaml.core.DatapackSchema.DIRECTORIES) {
            if (!token.isEmpty() && !dir.startsWith(token)) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("label", dir + "/");
            item.put("kind", 9);
            item.put("detail", "数据包目录");
            item.put("filterText", token.isEmpty() ? dir : token);
            item.put("insertText", dir + "/");
            item.put("documentation", Map.of("kind", "markdown", "value",
                    "`data/<namespace>/" + dir + "/<name>.json`"));
            items.add(item);
        }
        Map<String, Object> namespace = new LinkedHashMap<>();
        namespace.put("label", "namespace:");
        namespace.put("kind", 14);
        namespace.put("detail", "命名空间");
        namespace.put("insertText", "namespace: uniyaml");
        namespace.put("documentation", Map.of("kind", "markdown", "value",
                "路径简写使用的命名空间，默认 `uniyaml`。"));
        items.add(namespace);
        return items;
    }

    private static List<Object> datapackKeyItems(String dir, String token) {
        List<String> keys = switch (dir) {
            case "advancement" -> List.of("criteria", "display", "parent", "rewards",
                    "requirements", "sends_telemetry_event");
            case "loot_table" -> List.of("pools", "type", "random_sequence", "functions");
            case "item_modifier" -> List.of("function", "conditions");
            case "recipe" -> List.of("type");
            case "structure_set" -> List.of("structures", "placement", "random_sequence");
            case "template_pool" -> List.of("name", "fallback", "elements");
            case "dimension" -> List.of("type", "generator");
            case "worldgen/biome" -> List.of("temperature", "downfall", "effects", "spawners",
                    "spawn_costs", "carvers", "features");
            case "worldgen/configured_feature" -> List.of("type", "config");
            case "worldgen/placed_feature" -> List.of("feature", "placement");
            default -> dir.startsWith("tags/") ? List.of("values", "replace") : List.of();
        };
        List<Object> items = new ArrayList<>();
        for (String key : keys) {
            if (!token.isEmpty() && !key.startsWith(token)) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("label", key + ":");
            item.put("kind", 5);
            item.put("detail", "字段");
            item.put("filterText", token.isEmpty() ? key : token);
            item.put("insertText", key + ":");
            items.add(item);
        }
        return items;
    }


    private static List<Object> elementKeyItems(List<String> lines, int line, String prefix) {
        if (!prefix.matches("^\\s*-\\s+[A-Za-z0-9_]*:?\\s*$")) {
            return null;
        }
        if (prefix.matches(".*:\\s+$")) {
            return null; // 冒号后已经有空格：这是值的位置
        }
        String field = enclosingListField(lines, line);
        if (field == null) {
            return null;
        }
        int typeIndex = enclosingTypeIndex(lines, line);
        if (typeIndex < 0) {
            return null;
        }
        String type = valueOf(lines.get(typeIndex), "type");
        List<String> keys = elementKeys(type, field);
        if (keys.isEmpty()) {
            return null;
        }

        String token = prefix.substring(prefix.lastIndexOf('-') + 1).trim();
        boolean colon = token.endsWith(":");
        if (colon) {
            token = token.substring(0, token.length() - 1);
        }
        if (colon && keys.contains(token)) {
            return null;
        }

        List<String> matched = new ArrayList<>();
        for (String key : keys) {
            if (token.isEmpty() || key.startsWith(token)) {
                matched.add(key);
            }
        }
        if (matched.isEmpty()) {
            if (colon) {
                matched.addAll(keys);
            } else {
                return null; // 不像键前缀（例如 - gl），退回物品补全
            }
        }

        List<Object> items = new ArrayList<>();
        for (String key : matched) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("label", key + ":");
            item.put("kind", 14);
            item.put("detail", keyDescription(key));
            item.put("filterText", token + " " + key);
            item.put("insertText", key + ":");
            item.put("documentation", Map.of("kind", "markdown", "value",
                    "**" + key + "**\n\n" + keyDescription(key) + "\n\n可用键：" + String.join(", ", keys)
                            + "\n\n`" + type + "` · `" + field + "`"));
            items.add(item);
        }
        return items;
    }

    private static List<String> elementKeys(String type, String field) {
        return ContractLibrary.INSTANCE.get(type)
                .flatMap(entry -> entry.field(field))
                .map(ContractLibrary.Field::elementKeys)
                .orElse(List.of());
    }

    private static String enclosingListField(List<String> lines, int line) {
        int indent = contextIndent(lines, line);
        for (int i = Math.min(line, lines.size() - 1) - 1; i >= 0 && i > line - 40; i--) {
            String text = lines.get(i);
            if (text.trim().isEmpty() || text.trim().startsWith("#")) {
                continue;
            }
            if (indentOf(text).length() < indent) {
                String key = text.trim();
                if (key.equals("ingredients:") || key.equals("results:")) {
                    return key.substring(0, key.length() - 1);
                }
            }
        }
        return null;
    }

    private static String keyDescription(String key) {
        return switch (key) {
            case "item" -> L10n.tr("物品", "Item");
            case "tag" -> L10n.tr("标签", "Tag");
            case "fluid" -> "流体";
            case "id" -> "物品 / 流体";
            case "amount" -> "数量";
            case "count" -> "数量";
            case "chance" -> "概率";
            case "type" -> "元素类型";
            case "ingredients" -> "嵌套原料";
            case "components" -> "组件";
            default -> "字段";
        };
    }

    private static Slot slotAt(List<String> lines, int line, String prefix) {
        if (inBlock(lines, line, "recipe_remove")) {
            return null;
        }
        Matcher matcher = FLUID_INLINE.matcher(prefix);
        if (matcher.matches()) {
            return new Slot(SlotKind.FLUID, matcher.group(1), false,
                    quotedBefore(prefix, matcher.group(1)));
        }
        matcher = TAG_INLINE.matcher(prefix);
        if (matcher.matches()) {
            return new Slot(SlotKind.TAG, matcher.group(1), false,
                    quotedBefore(prefix, matcher.group(1)));
        }
        DatapackContext datapack = datapackContext(lines, line);
        if (datapack != null) {
            Matcher value = DATAPACK_VALUE.matcher(prefix);
            if (value.matches()) {
                return itemSlot(value.group(1), prefix);
            }
            value = LIST_ITEM.matcher(prefix);
            if (value.matches() && datapack.dir().startsWith("tags/")) {
                return itemSlot(value.group(1), prefix);
            }
        }
        matcher = RESULT_ID.matcher(prefix);
        if (matcher.matches()) {
            return itemSlot(matcher.group(1), prefix);
        }
        matcher = KEY_SYMBOL.matcher(prefix);
        if (matcher.matches()) {
            return itemSlot(matcher.group(1), prefix);
        }
        if (insideKeyMap(lines, line)) {
            matcher = SYMBOL_VALUE.matcher(prefix);
            if (matcher.matches() && !prefix.trim().endsWith(":")) {
                return itemSlot(matcher.group(1), prefix);
            }
        }
        // The key itself does not count, so a key name is never replaced by an id.
        if (!prefix.endsWith(":")) {
            matcher = ITEM_INLINE.matcher(prefix);
            if (matcher.matches()) {
                return itemSlot(matcher.group(1), prefix);
            }
        }
        matcher = LIST_ITEM.matcher(prefix);
        if (matcher.matches() && insideIngredients(lines, line)) {
            return itemSlot(matcher.group(1), prefix);
        }
        return null;
    }

    private static Slot itemSlot(String token, String prefix) {
        boolean quoted = quotedBefore(prefix, token);
        if (token.startsWith("#")) {
            return new Slot(SlotKind.TAG, token.substring(1), true, quoted);
        }
        return new Slot(SlotKind.ITEM, token, false, quoted);
    }

    private static boolean insideKeyMap(List<String> lines, int line) {
        int indent = contextIndent(lines, line);
        for (int i = Math.min(line, lines.size() - 1) - 1; i >= 0; i--) {
            String text = lines.get(i);
            if (text.trim().isEmpty() || text.trim().startsWith("#")) {
                continue;
            }
            int lineIndent = indentOf(text).length();
            if (lineIndent < indent) {
                return text.trim().equals("key:");
            }
        }
        return false;
    }

    private static boolean quotedBefore(String prefix, String token) {
        int start = prefix.length() - token.length();
        if (start <= 0) {
            return false;
        }
        char previous = prefix.charAt(start - 1);
        return previous == '"' || previous == '\'';
    }

    private record Candidate(String id, String name, int score) {
    }

    private static List<Object> itemItems(String token) {
        RegistrySnapshot snapshot = RegistrySnapshot.INSTANCE;
        if (!snapshot.loaded()) {
            return List.of();
        }
        Set<String> ids = new TreeSet<>();
        ids.addAll(snapshot.items());
        ids.addAll(snapshot.blocks());
        return scoredItems(ids, token);
    }

    private static List<Object> blockItems(String token) {
        RegistrySnapshot snapshot = RegistrySnapshot.INSTANCE;
        if (!snapshot.loaded()) {
            return List.of();
        }
        return scoredItems(new TreeSet<>(snapshot.blocks()), token);
    }

    private static List<Object> scoredItems(java.util.Collection<String> ids, String token) {
        String needle = token == null ? "" : token.toLowerCase(Locale.ROOT);
        List<Candidate> candidates = new ArrayList<>();
        for (String id : ids) {
            String name = ItemNames.INSTANCE.nameOf(id);
            int score = score(needle, id, name);
            if (score >= 0) {
                candidates.add(new Candidate(id, name, score));
            }
        }
        candidates.sort((a, b) -> a.score() != b.score()
                ? Integer.compare(a.score(), b.score())
                : a.id().compareTo(b.id()));

        List<Object> items = new ArrayList<>();
        for (Candidate candidate : candidates.subList(0, Math.min(60, candidates.size()))) {
            String id = candidate.id();
            String name = candidate.name();
            String[] pinyin = pinyinOf(name);
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("label", id);
            item.put("kind", 12);
            item.put("detail", name == null ? L10n.tr("（无显示名）", "(no display name)") : name);
            item.put("filterText", filterText(token, id, name, pinyin));
            item.put("sortText", candidate.score() + id);
            item.put("insertText", id);
            if (name != null) {
                item.put("documentation", Map.of("kind", "markdown", "value",
                        "**" + name + "**\n\n`" + id + "`\n\n类型：物品"));
            }
            items.add(item);
        }
        return items;
    }

    private static int score(String needle, String id, String name) {
        if (needle.isEmpty()) {
            return 9;
        }
        String lowerId = id.toLowerCase(Locale.ROOT);
        String path = lowerId.substring(lowerId.indexOf(':') + 1);
        String lowerName = name == null ? "" : name.toLowerCase(Locale.ROOT);
        String[] pinyin = pinyinOf(name);
        boolean ascii = needle.matches("[a-z0-9_\\-]+");
        boolean pinyinMatch = ascii && (pinyin[0].contains(needle)
                || pinyin[1].contains(needle));
        boolean nameMatch = lowerName.contains(needle);
        boolean idMatch = lowerId.contains(needle);
        if (!idMatch && !nameMatch && !pinyinMatch) {
            return -1;
        }
        if (path.equals(needle)) {
            return 0;
        }
        // Otherwise ids like black_* push glass out of the top 60.
        if (ascii && (pinyin[0].equals(needle) || pinyin[1].equals(needle))) {
            return 1;
        }
        if (path.startsWith(needle)) {
            return 2;
        }
        if (lowerId.startsWith(needle)) {
            return 3;
        }
        if (lowerName.startsWith(needle)) {
            return 4;
        }
        if (nameMatch) {
            return 5;
        }
        if (pinyin[0].startsWith(needle) || pinyin[1].startsWith(needle)) {
            return 6;
        }
        if (pinyinMatch) {
            return 7;
        }
        return 8;
    }

    private static String[] pinyinOf(String name) {
        if (name == null) {
            return new String[]{"", ""};
        }
        return PINYIN_CACHE.computeIfAbsent(name,
                key -> new String[]{com.uniyaml.core.registry.Pinyin.full(key),
                        com.uniyaml.core.registry.Pinyin.initials(key)});
    }

    private static String filterText(String token, String id, String name, String[] pinyin) {
        StringBuilder text = new StringBuilder(token == null ? "" : token).append(' ').append(id);
        if (name != null) {
            text.append(' ').append(name);
        }
        if (pinyin[0] != null && !pinyin[0].isEmpty()) {
            text.append(' ').append(pinyin[0]).append(' ').append(pinyin[1]);
        }
        return text.toString();
    }

    private static List<Object> tagItems(String token, boolean withHash, boolean quoted) {
        RegistrySnapshot snapshot = RegistrySnapshot.INSTANCE;
        if (!snapshot.loaded()) {
            return List.of();
        }
        String needle = token == null ? "" : token.toLowerCase(Locale.ROOT);
        Set<String> tags = new TreeSet<>();
        tags.addAll(snapshot.itemTags());
        tags.addAll(snapshot.blockTags());

        List<Object> items = new ArrayList<>();
        List<String> ordered = new ArrayList<>(tags);
        ordered.sort((a, b) -> {
            int scoreA = tagScore(needle, a);
            int scoreB = tagScore(needle, b);
            return scoreA != scoreB ? Integer.compare(scoreA, scoreB) : a.compareTo(b);
        });
        int count = 0;
        for (String id : ordered) {
            if (tagScore(needle, id) < 0) {
                continue;
            }
            if (count++ >= 60) {
                break;
            }
            List<String> content = snapshot.tagItems(id);
            if (content.isEmpty()) {
                content = snapshot.tagBlocks(id);
            }
            StringBuilder preview = new StringBuilder();
            int shown = 0;
            for (String member : content) {
                if (shown++ >= 12) {
                    preview.append("- …（共 ").append(content.size()).append(" 个）");
                    break;
                }
                String name = ItemNames.INSTANCE.nameOf(member);
                preview.append("- ").append(name == null ? member : name)
                        .append(" (`").append(member).append("`)\n");
            }
            String label = "#" + id;
            String insertText;
            if (!withHash) {
                insertText = id;
            } else if (quoted) {
                insertText = label;
            } else {
                // `#` starts a YAML comment, so the tag must be quoted.
                insertText = "\"" + label + "\"";
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("label", label);
            item.put("kind", 12);
            item.put("detail", "标签 · " + content.size() + " 项");
            item.put("filterText", (token == null ? "" : token) + " " + id + " " + label);
            item.put("insertText", insertText);
            item.put("documentation", Map.of("kind", "markdown", "value",
                    "**" + label + "**\n\n" + L10n.tr("成员（", "Members (") + content.size() + L10n.tr(L10n.tr("）\n\n", ")\n\n"), ")\n\n")
                            + (content.isEmpty()
                                    ? "未记录（启动服务端后生成）"
                                    : preview.toString())));
            items.add(item);
        }
        return items;
    }

    private static int tagScore(String needle, String id) {
        String lower = id.toLowerCase(Locale.ROOT);
        if (needle.isEmpty()) {
            return 0;
        }
        String path = lower.substring(lower.indexOf(':') + 1);
        if (lower.equals(needle) || path.equals(needle)) {
            return 0;
        }
        if (path.startsWith(needle)) {
            return 1;
        }
        if (lower.startsWith(needle)) {
            return 2;
        }
        if (lower.contains(needle)) {
            return 3;
        }
        return -1;
    }

    private static List<Object> fluidItems(String token) {
        RegistrySnapshot snapshot = RegistrySnapshot.INSTANCE;
        if (!snapshot.loaded() || snapshot.fluids().isEmpty()) {
            return itemItems(token);
        }
        String needle = token == null ? "" : token.toLowerCase(Locale.ROOT);
        List<Candidate> candidates = new ArrayList<>();
        for (String id : snapshot.fluids()) {
            String path = id.substring(id.indexOf(':') + 1);
            if (path.startsWith("flowing_") || path.equals("flow") || path.equals("empty")) {
                continue;
            }
            String name = ItemNames.INSTANCE.fluidNameOf(id);
            int score = score(needle, id, name);
            if (score >= 0) {
                candidates.add(new Candidate(id, name, score));
            }
        }
        candidates.sort((a, b) -> a.score() != b.score()
                ? Integer.compare(a.score(), b.score())
                : a.id().compareTo(b.id()));

        List<Object> items = new ArrayList<>();
        for (Candidate candidate : candidates.subList(0, Math.min(40, candidates.size()))) {
            String id = candidate.id();
            String name = candidate.name();
            String[] pinyin = pinyinOf(name);
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("label", "💧 " + id);
            item.put("kind", 12);
            item.put("detail", "流体 · " + (name == null ? id : name));
            item.put("filterText", filterText(token, id, name, pinyin));
            item.put("sortText", candidate.score() + id);
            item.put("insertText", id);
            item.put("documentation", Map.of("kind", "markdown", "value",
                    "**" + (name == null ? id : name) + "**\n\n`" + id + "`\n\n类型：流体"));
            items.add(item);
        }
        return items;
    }

    private static boolean insideIngredients(List<String> lines, int line) {
        int indent = contextIndent(lines, line);
        for (int i = line - 1; i >= 0 && i > line - 40; i--) {
            String text = lines.get(i);
            if (text.trim().isEmpty() || text.trim().startsWith("#")) {
                continue;
            }
            if (indentOf(text).length() < indent && text.trim().equals("ingredients:")) {
                return true;
            }
        }
        return false;
    }

    private static boolean inBlock(List<String> lines, int line, String key) {
        int indent = contextIndent(lines, line);
        for (int i = Math.min(line, lines.size() - 1) - 1; i >= 0; i--) {
            String text = lines.get(i);
            if (text.trim().isEmpty() || text.trim().startsWith("#")) {
                continue;
            }
            int lineIndent = indentOf(text).length();
            if (lineIndent < indent && text.trim().equals(key + ":")) {
                return true;
            }
            if (lineIndent == 0) {
                return false;
            }
        }
        return false;
    }

    private static Object conditionsItem(int indent) {
        String pad = " ".repeat(Math.max(0, indent));
        String text = pad + "neoforge:conditions:\n"
                + pad + "  - type: neoforge:mod_loaded\n"
                + pad + "    modid: ${1:create}";
        return replaceLine(snippet("conditions", "配方条件（NeoForge）", text, "1conditions"));
    }

    private static List<Object> newRecipeTemplateItems(List<String> lines, int idIndent) {
        String fullId = nextRecipeId(lines);
        List<Object> items = new ArrayList<>();
        int order = 0;
        for (RecipeTemplate template : TEMPLATES) {
            String text = templateBodyWithId(template, idIndent, fullId);
            items.add(replaceLine(documented(filtered(snippet(template.type(),
                            L10n.tr("配方模板 · ", "Recipe template · ") + LspText.templateDisplay(template.display()), text, "0" + order++),
                    template.type() + " " + LspText.templateDisplay(template.display())), templateDocumentation(template))));
        }
        for (String type : generatedTypes()) {
            String body = generatedBodyWithId(type, idIndent, fullId, 2);
            if (body == null) {
                continue;
            }
            items.add(replaceLine(documented(filtered(snippet(type, L10n.tr("配方模板 · 已验证示例", "Recipe template · verified example"),
                            body, "1" + order++), type), generatedDocumentation(type))));
        }
        return items;
    }

    private static String nextRecipeId(List<String> lines) {
        java.util.Set<String> used = new java.util.HashSet<>();
        for (String text : lines) {
            String trim = text.trim();
            if (trim.matches("^[a-z0-9_.-]+:[a-z0-9_./-]+:\\s*$")) {
                used.add(trim.substring(0, trim.length() - 1));
            }
        }
        String base = "uniyaml:new_recipe";
        if (!used.contains(base)) {
            return base;
        }
        for (int i = 2; i < 1000; i++) {
            String candidate = base + "_" + i;
            if (!used.contains(candidate)) {
                return candidate;
            }
        }
        return base + "_" + System.currentTimeMillis();
    }

    private static List<Object> directiveItems(List<String> lines) {
        java.util.Set<String> existing = new java.util.HashSet<>();
        for (String text : lines) {
            if (indentOf(text).isEmpty() && text.trim().endsWith(":")) {
                existing.add(text.trim().substring(0, text.trim().length() - 1));
            }
        }
        List<Object> items = new ArrayList<>();
        for (Directive directive : DirectiveRegistry.builtin().all()) {
            if (existing.contains(directive.id())) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("label", directive.id() + ":");
            item.put("filterText", directive.id());
            item.put("insertText", directive.id() + ":");
            item.put("kind", 9);
            item.put("sortText", (java.util.Set.of("recipes", "loot", "advancement",
                    "datapack", "worldgen", "items", "blocks", "tags")
                    .contains(directive.id()) ? "0" : "1") + directive.id());
            item.put("detail", directive.kind().label() + " · "
                    + Phase.of(directive.id()).label());
            item.put("documentation", Map.of("kind", "markdown", "value",
                    directive.doc() + (directive.example().isBlank() ? ""
                            : "\n\n```yaml\n" + directive.example() + "\n```")));
            items.add(item);
        }
        return items;
    }


    private static List<Object> onCompletion(CompletionContext.Ctx ctx, List<String> lines,
                                             int line, String prefix) {
        if (!ctx.in("on")) {
            return null;
        }
        List<String> path = ctx.path();
        if (path.contains("when")) {
            return null;   // 条件表达式交给 whenCompletion
        }
        String current = line < lines.size() ? lines.get(line).trim() : "";
        boolean listItem = current.startsWith("- ");

        int doIndex = path.lastIndexOf("do");
        if (doIndex < 0) {
            if ("event".equals(ctx.key()) && ctx.slot() == CompletionContext.Slot.VALUE) {
                return eventItems(prefix);
            }
            return bindingItems(prefix);
        }

        String actionId = null;
        String field = null;
        for (int i = doIndex + 1; i < path.size(); i++) {
            String segment = path.get(i);
            if ("*".equals(segment)) {
                continue;
            }
            if (actionId == null) {
                actionId = segment;
            } else if (field == null) {
                field = segment;
            }
        }
        if (actionId == null && listItem) {
            return actionItems(prefix);
        }
        if (actionId == null) {
            return bindingItems(prefix);
        }
        if (field == null) {
            return ctx.slot() == CompletionContext.Slot.VALUE ? null
                    : actionFieldItems(actionId, prefix);
        }
        return actionValueItems(actionId, field, prefix);
    }
    private static List<Object> bindingItems(String prefix) {
        List<Object> items = new ArrayList<>();
        items.add(plainItem("event", "事件名，例如 player.logged_in", 10, prefix));
        items.add(plainItem("when", "条件表达式列表（可选）", 10, prefix));
        items.add(plainItem("do", "动作列表", 10, prefix));
        return items;
    }

    private static List<Object> eventItems(String prefix) {
        List<Object> items = new ArrayList<>();
        String token = listToken(prefix);
        for (var event : com.uniyaml.core.event.EventRegistry.all()) {
            if (!matchesToken(event.id(), token)) {
                continue;
            }
            items.add(plainItem(event.id(), event.doc()
                    + (event.wired() ? "" : "（未接线）"), 12, token));
        }
        return items;
    }

    private static List<Object> actionItems(String prefix) {
        List<Object> items = new ArrayList<>();
        String token = listToken(prefix);
        for (var action : com.uniyaml.core.event.ActionRegistry.all()) {
            if (!matchesToken(action.id(), token)) {
                continue;
            }
            items.add(plainItem(action.id(), action.doc(), 10, token));
        }
        return items;
    }

    private static List<Object> actionFieldItems(String actionId, String prefix) {
        var spec = com.uniyaml.core.event.ActionRegistry.get(actionId).orElse(null);
        if (spec == null) {
            return null;
        }
        List<Object> items = new ArrayList<>();
        String token = listToken(prefix);
        for (var field : spec.fields().values()) {
            if (!matchesToken(field.name(), token)) {
                continue;
            }
            Map<String, Object> item = plainItem(field.name(), field.doc(), 10, token);
            item.put("insertText", field.name() + ": ");
            items.add(item);
        }
        return items;
    }

    private static List<Object> actionValueItems(String actionId, String field, String prefix) {
        String token = valueToken(prefix);
        return switch (actionId + "." + field) {
            case "give.item" -> itemItems(token);
            case "set_block.block" -> blockItems(token);
            case "effect.id" -> effectItems(token);
            default -> null;
        };
    }

    private static List<Object> tagsCompletion(CompletionContext.Ctx ctx, List<String> lines,
                                               int line, String prefix) {
        if (!ctx.in("tags")) {
            return null;
        }
        List<String> path = ctx.path();
        String token = valueToken(prefix);
        int kindIndex = -1;
        for (int i = 1; i < path.size(); i++) {
            if (com.uniyaml.core.tags.TagCollector.kinds().contains(path.get(i))) {
                kindIndex = i;
                break;
            }
        }
        if (kindIndex < 0) {
            return tagKindItems(token);
        }
        String kind = path.get(kindIndex);
        int depth = path.size() - kindIndex - 1;
        if (depth == 0) {
            return tagKindItems(token);
        }
        if (depth == 1) {
            return tagIdItems(kind, token);
        }
        if (depth == 2) {
            return tagEditItems(token);
        }
        return tagMemberItems(kind, token);
    }

    private static List<Object> tagKindItems(String token) {
        List<Object> items = new ArrayList<>();
        for (String kind : new java.util.TreeSet<>(com.uniyaml.core.tags.TagCollector.kinds())) {
            if (!matchesToken(kind, token)) {
                continue;
            }
            items.add(plainItem(kind + ":", "标签种类", 10, token));
        }
        return items;
    }

    private static List<Object> tagEditItems(String token) {
        List<Object> items = new ArrayList<>();
        items.add(plainItem("add", "往标签里加条目", 10, token));
        items.add(plainItem("replace", "整体替换标签内容", 10, token));
        return items;
    }

    private static List<Object> tagMemberItems(String kind, String token) {
        if (token.startsWith("#")) {
            return tagIdItems(kind, token.substring(1));
        }
        return switch (kind) {
            case "item" -> itemItems(token);
            case "block" -> blockItems(token);
            case "fluid" -> fluidItems(token);
            default -> null;
        };
    }
    /**
     * Completion for the scalar-map patch directives ({@code items_patch}, {@code blocks_patch},
     * {@code entity_attributes}): first level is the target id, second level is the field.
     */
    private static List<Object> scalarPatchCompletion(CompletionContext.Ctx ctx, String prefix) {
        String token = valueToken(prefix);
        List<String> path = ctx.path();
        if (ctx.in("items_patch")) {
            if (path.size() <= 1) {
                return itemItems(token);
            }
            if (path.size() == 2 && ctx.slot() == CompletionContext.Slot.KEY) {
                return fieldItemsOf(com.uniyaml.core.content.ItemPatchCollector.FIELDS, token);
            }
            return null;
        }
        if (ctx.in("blocks_patch")) {
            if (path.size() <= 1) {
                return blockItems(token);
            }
            if (ctx.slot() == CompletionContext.Slot.VALUE && "sound".equals(ctx.key())) {
                return soundItems(token);
            }
            if (path.size() == 2 && ctx.slot() == CompletionContext.Slot.KEY) {
                return fieldItemsOf(com.uniyaml.core.content.BlockPatchCollector.FIELDS, token);
            }
            return null;
        }
        if (ctx.in("entity_attributes")) {
            if (path.size() == 2 && ctx.slot() == CompletionContext.Slot.KEY) {
                return fieldItemsOf(
                        new java.util.LinkedHashSet<>(
                                com.uniyaml.core.content.EntityAttributeCollector.SHORT_NAMES),
                        token);
            }
            return null;
        }
        return null;
    }

    private static List<Object> soundItems(String token) {
        List<Object> items = new ArrayList<>();
        for (String sound : new java.util.LinkedHashSet<>(
                com.uniyaml.core.content.BlockPatchCollector.SOUND_NAMES)) {
            if (!matchesToken(sound, token)) {
                continue;
            }
            Map<String, Object> item = plainItem(sound, "声音", 6, token);
            items.add(item);
        }
        return items;
    }

    private static List<Object> patchCompletion(CompletionContext.Ctx ctx, String prefix) {
        if (!ctx.in("recipes_patch")) {
            return null;
        }
        List<String> path = ctx.path();
        String token = valueToken(prefix);
        boolean value = ctx.slot() == CompletionContext.Slot.VALUE;
        if (path.contains("match")) {
            if (value && "type".equals(ctx.key())) {
                return typeItems();
            }
            if (value && ("output".equals(ctx.key()) || "input".equals(ctx.key())
                    || "id".equals(ctx.key()))) {
                return itemItems(token);
            }
            return matchFilterItems(token);
        }
        if (path.contains("replace_input") || path.contains("replace_output")) {
            if (value && ("from".equals(ctx.key()) || "to".equals(ctx.key()))) {
                return itemItems(token);
            }
            return replacementKeyItems(token);
        }
        return patchFieldItems(token);
    }

    private static List<Object> patchFieldItems(String token) {
        List<Object> items = new ArrayList<>();
        items.add(plainItem("match", "筛选要改写的配方（type/id/output/input/mod）", 10, token));
        items.add(plainItem("replace_input", "替换原料", 10, token));
        items.add(plainItem("replace_output", "替换产物", 10, token));
        return items;
    }

    private static List<Object> matchFilterItems(String token) {
        List<Object> items = new ArrayList<>();
        items.add(plainItem("type", "配方类型，例如 create:crushing", 10, token));
        items.add(plainItem("id", "配方 id", 10, token));
        items.add(plainItem("output", "产物是某个物品的配方", 10, token));
        items.add(plainItem("input", "原料含某个物品的配方", 10, token));
        items.add(plainItem("mod", "按模组命名空间过滤", 10, token));
        return items;
    }

    private static List<Object> replacementKeyItems(String token) {
        List<Object> items = new ArrayList<>();
        items.add(plainItem("from", "被替换的物品", 10, token));
        items.add(plainItem("to", "替换成什么", 10, token));
        return items;
    }

    private static List<Object> contentCompletion(CompletionContext.Ctx ctx, String prefix,
                                                  String current) {
        boolean items = ctx.in("items");
        boolean blocks = ctx.in("blocks");
        if (!items && !blocks) {
            return null;
        }
        List<String> path = ctx.path();
        String token = valueToken(prefix);
        boolean typingKey = current.trim().endsWith(":");
        if (path.size() <= 1) {
            return null;
        }
        if (path.size() == 2 || typingKey) {
            return items ? fieldItemsOf(com.uniyaml.core.content.ContentCollector.itemFields(), token)
                    : fieldItemsOf(com.uniyaml.core.content.ContentCollector.blockFields(), token);
        }
        String field = ctx.key();
        List<String> values = items ? itemEnumValues(field) : blockEnumValues(field);
        if (values == null) {
            return null;
        }
        List<Object> candidates = new ArrayList<>();
        for (String value : values) {
            if (!matchesToken(value, token)) {
                continue;
            }
            candidates.add(plainItem(value, "可选值", 12, token));
        }
        return candidates;
    }

    private static List<Object> fieldItemsOf(java.util.Set<String> fields, String token) {
        List<Object> items = new ArrayList<>();
        for (String field : new java.util.TreeSet<>(fields)) {
            if (!matchesToken(field, token)) {
                continue;
            }
            Map<String, Object> item = plainItem(field, "字段", 10, token);
            item.put("insertText", field + ": ");
            items.add(item);
        }
        return items;
    }

    private static List<String> itemEnumValues(String field) {
        return switch (field) {
            case "rarity" -> com.uniyaml.core.content.ContentCollector.rarities();
            case "tool" -> com.uniyaml.core.content.ContentCollector.tools();
            case "tier" -> com.uniyaml.core.content.ContentCollector.tiers();
            case "model" -> java.util.List.of("generated", "handheld");
            default -> null;
        };
    }

    private static List<String> blockEnumValues(String field) {
        return switch (field) {
            case "sound" -> com.uniyaml.core.content.ContentCollector.sounds();
            case "block_type" -> com.uniyaml.core.content.ContentCollector.blockTypes();
            case "model_type" -> java.util.List.of("cube_all", "cube_bottom_top", "cube_column",
                    "slab", "stairs", "fence", "wall", "button", "pressure_plate");
            default -> null;
        };
    }

    private static List<Object> advancementCompletion(CompletionContext.Ctx ctx, String prefix,
                                                      String current) {
        if (!ctx.in("advancement")) {
            return null;
        }
        List<String> path = ctx.path();
        String token = valueToken(prefix);
        boolean typingKey = current.trim().endsWith(":");
        if (path.size() <= 1) {
            return null;
        }
        if (path.size() == 2 || typingKey) {
            List<Object> items = new ArrayList<>();
            String[][] fields = {
                    {"title", "显示标题"}, {"description", "描述"}, {"icon", "图标物品"},
                    {"background", "背景贴图（仅根进度）"}, {"frame", "边框：task/goal/challenge"},
                    {"show_toast", "是否弹提示"}, {"announce_to_chat", "是否播报"},
                    {"hidden", "是否隐藏"}, {"parent", "父进度 id"}, {"criteria", "完成条件"},
                    {"requirements", "条件分组"}, {"rewards", "奖励"},
            };
            for (String[] field : fields) {
                if (!matchesToken(field[0], token)) {
                    continue;
                }
                Map<String, Object> item = plainItem(field[0], field[1], 10, token);
                item.put("insertText", field[0] + ": ");
                items.add(item);
            }
            return items;
        }
        return switch (ctx.key()) {
            case "icon" -> itemItems(token);
            case "frame" -> plainValues(java.util.List.of("task", "goal", "challenge"), token);
            case "parent" -> universeValues("advancement", "进度", token);
            default -> null;
        };
    }

    private static List<Object> worldgenCompletion(CompletionContext.Ctx ctx, String prefix,
                                                   String current) {
        if (!ctx.in("worldgen")) {
            return null;
        }
        List<String> path = ctx.path();
        String token = valueToken(prefix);
        boolean typingKey = current.trim().endsWith(":");
        if (path.size() <= 1) {
            return null;
        }
        boolean inOre = path.contains("ore");
        if (!inOre) {
            if (path.size() == 2 || typingKey) {
                return plainList(java.util.List.of("ore"), "字段", token);
            }
            return null;
        }
        if (ctx.slot() == CompletionContext.Slot.VALUE) {
            return switch (ctx.key()) {
                case "block" -> blockItems(token);
                case "biomes", "biome" -> universeValues("biome", "生物群系", token);
                default -> null;
            };
        }
        String[][] oreFields = {
                {"block", "矿石方块 id"}, {"size", "矿脉大小"}, {"count", "每区块尝试次数"},
                {"targets", "替换哪些方块"}, {"height", "高度范围"}, {"biomes", "允许的生物群系"},
                {"step", "生成阶段"}, {"discard_chance_on_air_exposure", "暴露在空气中丢弃概率"},
        };
        List<Object> items = new ArrayList<>();
        for (String[] field : oreFields) {
            if (!matchesToken(field[0], token)) {
                continue;
            }
            Map<String, Object> item = plainItem(field[0], field[1], 10, token);
            item.put("insertText", field[0] + ": ");
            items.add(item);
        }
        return items;
    }

    /** Completion inside a {@code structures:} body: field names, controller ids, booleans. */
    private static List<Object> structuresCompletion(CompletionContext.Ctx ctx, String prefix,
                                                     String current) {
        if (!ctx.in("structures") || ctx.path().size() <= 1) {
            return null;
        }
        String token = valueToken(prefix);
        if (ctx.slot() == CompletionContext.Slot.VALUE) {
            if ("controller".equals(ctx.key())) {
                return blockItems(token);
            }
            if ("mirror".equals(ctx.key()) || "rotate".equals(ctx.key())) {
                return plainValues(java.util.List.of("true", "false"), token);
            }
            return null;
        }
        String[][] fields = {
                {"controller", "控制方块 id：右键它时按图案检测"},
                {"layers", "每层一个字符串；层内每行是 z 方向一行"},
                {"palette", "字符 -> 方块 id / #标签 / air / any / {block, states}"},
                {"anchor", "控制方块在图案里的位置 [x, y, z]"},
                {"mirror", "允许镜像（默认 true）"},
                {"rotate", "允许四个朝向（默认 true）"},
        };
        List<Object> items = new ArrayList<>();
        for (String[] field : fields) {
            if (!matchesToken(field[0], token)) {
                continue;
            }
            Map<String, Object> item = plainItem(field[0], field[1], 10, token);
            item.put("insertText", field[0] + ": ");
            items.add(item);
        }
        return items.isEmpty() ? null : items;
    }

    private static List<Object> plainValues(java.util.List<String> values, String token) {        List<Object> items = new ArrayList<>();
        for (String value : values) {
            if (matchesToken(value, token)) {
                items.add(plainItem(value, "可选值", 12, token));
            }
        }
        return items;
    }

    private static List<Object> plainList(java.util.List<String> values, String detail, String token) {
        List<Object> items = new ArrayList<>();
        for (String value : values) {
            Map<String, Object> item = plainItem(value, detail, 10, token);
            item.put("insertText", value + ": ");
            items.add(item);
        }
        return items;
    }

    private static List<Object> universeValues(String kind, String detail, String token) {
        List<Object> items = new ArrayList<>();
        for (String id : new java.util.TreeSet<>(
                com.uniyaml.core.registry.UniverseSnapshot.INSTANCE.ids(kind))) {
            if (!matchesToken(id, token)) {
                continue;
            }
            items.add(plainItem(id, detail, 12, token));
        }
        return items.isEmpty() ? null : items;
    }

    private static List<Object> assertCompletion(CompletionContext.Ctx ctx, String prefix) {
        if (!ctx.in("assert")) {
            return null;
        }
        List<String> path = ctx.path();
        String token = valueToken(prefix);
        if (path.size() == 1) {
            return plainList(com.uniyaml.core.assertion.Assertion.KINDS, "断言谓词", token);
        }
        String kind = path.get(path.size() - 1);
        boolean value = ctx.slot() == CompletionContext.Slot.VALUE;
        if (!value) {
            return plainList(com.uniyaml.core.assertion.Assertion.KINDS, "断言谓词", token);
        }
        return switch (kind) {
            case "no_recipe_outputs" -> itemItems(token);
            case "every_item_has_lang" -> plainValues(java.util.List.of("en_us", "zh_cn"), token);
            case "all_references_exist" -> plainValues(java.util.List.of("true", "false"), token);
            case "no_cycle_outside" -> itemItems(token);
            default -> null;
        };
    }

    private static List<Object> generateCompletion(CompletionContext.Ctx ctx, String prefix,
                                                   String current) {
        if (!ctx.in("generate")) {
            return null;
        }
        List<String> path = ctx.path();
        String token = valueToken(prefix);
        boolean value = ctx.slot() == CompletionContext.Slot.VALUE;
        boolean typingKey = current.trim().endsWith(":");
        if (path.contains("for_each")) {
            if (value && "items".equals(ctx.key())) {
                return itemItems(token);
            }
            if (value && "tag".equals(ctx.key())) {
                return tagIdItems("item", stripHash(token));
            }
            return plainList(java.util.List.of("items", "tag"), "数据源", token);
        }
        if (value && "as".equals(ctx.key())) {
            return null;
        }
        if (!typingKey && !value && !path.isEmpty()) {
            List<Object> directives = new ArrayList<>();
            for (com.uniyaml.core.Directive directive : com.uniyaml.core.DirectiveRegistry.builtin().all()) {
                Map<String, Object> item = plainItem(directive.id() + ":", "载荷指令", 9, token);
                item.put("detail", directive.doc());
                directives.add(item);
            }
            return directives;
        }
        List<Object> items = new ArrayList<>();
        items.add(plainItem("for_each", "数据源（items / tag）", 10, token));
        items.add(plainItem("as", "变量名，载荷里用 ${名} 引用", 10, token));
        return items;
    }

    private static List<Object> whenCompletion(CompletionContext.Ctx ctx, List<String> lines,
                                               int line, String prefix) {
        if (!ctx.in("on") || !ctx.path().contains("when")) {
            return null;
        }
        boolean scalarItem = line < lines.size() && lines.get(line).trim().startsWith("- ");
        if (ctx.slot() == CompletionContext.Slot.KEY && !scalarItem) {
            return null;
        }
        String token = listToken(prefix).replaceAll("^[\"']", "");
        String eventId = currentEventId(lines, line);
        List<com.uniyaml.core.event.PropertySpec> properties = eventId == null
                ? java.util.List.of()
                : com.uniyaml.core.event.EventRegistry.get(eventId)
                .map(com.uniyaml.core.event.EventSpec::properties)
                .orElse(java.util.List.of());

        int dot = token.lastIndexOf('.');
        if (dot > 0) {
            String root = token.substring(0, dot);
            String leafToken = token.substring(dot + 1);
            List<Object> items = new ArrayList<>();
            for (com.uniyaml.core.event.PropertySpec property : properties) {
                String name = property.name();
                if (!name.startsWith(root + ".")) {
                    continue;
                }
                String leaf = name.substring(name.lastIndexOf('.') + 1);
                if (!matchesToken(leaf, leafToken)) {
                    continue;
                }
                items.add(plainItem(leaf, property.type().label() + " · " + property.doc(), 12,
                        leafToken));
            }
            return items.isEmpty() ? null : items;
        }

        List<Object> items = new ArrayList<>();
        items.add(plainItem("player.", "当前玩家", 9, ""));
        items.add(plainItem("event.", "本次事件的属性", 9, ""));
        items.add(plainItem("level.", "当前世界", 9, ""));
        for (com.uniyaml.core.event.PropertySpec property : properties) {
            items.add(plainItem(property.name(), property.type().label() + " · " + property.doc(),
                    12, token));
        }
        return items;
    }

    private static String currentEventId(List<String> lines, int line) {
        for (int i = Math.min(line, lines.size() - 1); i >= 0; i--) {
            String trimmed = lines.get(i).trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue;
            }
            if (indentLength(lines, i) == 0 && !trimmed.startsWith("event")) {
                return null;
            }
            if (trimmed.matches("-?\\s*event\\s*:.*")) {
                String value = trimmed.substring(trimmed.indexOf(':') + 1).trim();
                if (!value.isEmpty()) {
                    return value.split("\\s+")[0];
                }
            }
        }
        return null;
    }

    private static List<Object> recipeRemoveCompletion(CompletionContext.Ctx ctx, String prefix,
                                                       String current) {
        if (!ctx.in("recipe_remove")) {
            return null;
        }
        String token = listToken(prefix);
        boolean typingKey = current.trim().endsWith(":");
        if (!typingKey && ctx.slot() == CompletionContext.Slot.VALUE) {
            return switch (ctx.key()) {
                case "type" -> typeItems();
                case "output", "input", "id" -> itemItems(token);
                case "allow_orphans" -> plainValues(java.util.List.of("true", "false"), token);
                default -> null;
            };
        }
        String[][] fields = {
                {"type", "按配方类型筛选"}, {"id", "按配方 id 筛选"},
                {"output", "产物是某个物品"}, {"input", "原料含某个物品"},
                {"mod", "按模组命名空间"}, {"allow_orphans", "允许删成孤儿（默认拒绝）"},
        };
        List<Object> items = new ArrayList<>();
        for (String[] field : fields) {
            if (!matchesToken(field[0], token)) {
                continue;
            }
            Map<String, Object> item = plainItem(field[0], field[1], 10, token);
            item.put("insertText", field[0] + ": ");
            items.add(item);
        }
        return items;
    }

    private static List<Object> directiveFieldsCompletion(CompletionContext.Ctx ctx, String prefix,
                                                          String current) {
        String directive = ctx.directive();
        if (!"topology".equals(directive) && !"debug".equals(directive)) {
            return null;
        }
        String token = valueToken(prefix);
        boolean typingKey = current.trim().endsWith(":");
        if (!typingKey && ctx.slot() == CompletionContext.Slot.VALUE) {
            if ("level".equals(ctx.key())) {
                return plainValues(java.util.List.of("info", "warn", "error"), token);
            }
            if ("allowed_orphans".equals(ctx.key()) || "allowed_cycles".equals(ctx.key())) {
                return itemItems(token);
            }
            return null;
        }
        var definition = com.uniyaml.core.DirectiveRegistry.builtin().get(directive).orElse(null);
        if (definition == null) {
            return null;
        }
        List<Object> items = new ArrayList<>();
        for (var field : definition.fields()) {
            if (!matchesToken(field.name(), token)) {
                continue;
            }
            Map<String, Object> item = plainItem(field.name(), field.doc(), 10, token);
            item.put("insertText", field.name() + ": ");
            items.add(item);
        }
        return items;
    }

    private static List<Object> lootCompletion(CompletionContext.Ctx ctx, List<String> lines,
                                               int line, String prefix) {
        if (!ctx.in("loot")) {
            return null;
        }
        List<String> path = ctx.path();
        String token = valueToken(prefix);
        int baseIndent = directiveIndent(lines, line);
        int currentIndent = indentLength(lines, line);
        if (path.size() == 1) {
            return lootTargetItems(token);
        }
        if (path.size() == 2) {
            return currentIndent <= baseIndent + 2 ? lootTargetItems(token)
                    : lootEntryFieldItems(token);
        }
        if (path.contains("drops")) {
            if (ctx.slot() == CompletionContext.Slot.VALUE && "item".equals(ctx.key())) {
                return itemItems(token);
            }
            if (ctx.slot() == CompletionContext.Slot.VALUE && "tag".equals(ctx.key())) {
                return tagItems(stripHash(token), token.startsWith("#"), false);
            }
            return dropFieldItems(token);
        }
        if (path.contains("remove") || path.contains("replace")) {
            return token.startsWith("#") ? tagIdItems("item", stripHash(token)) : itemItems(token);
        }
        return null;
    }

    private static List<Object> lootTargetItems(String token) {
        List<Object> items = new ArrayList<>();
        for (String id : new java.util.TreeSet<>(
                com.uniyaml.core.registry.UniverseSnapshot.INSTANCE.lootTables().keySet())) {
            if (!matchesToken(id, token)) {
                continue;
            }
            items.add(plainItem(id + ":", "已有战利品表", 12, token));
        }
        return items.isEmpty() ? null : items;
    }

    private static List<Object> lootEntryFieldItems(String token) {
        List<Object> items = new ArrayList<>();
        items.add(plainItem("drops", "掉落项（每项一条独立池）", 10, token));
        items.add(plainItem("table", "完整原版表 JSON（与 drops 二选一）", 10, token));
        items.add(plainItem("remove", "从已有表里移除条目（数据面）", 10, token));
        items.add(plainItem("replace", "替换已有表里的条目", 10, token));
        items.add(plainItem("rolls", "池的 rolls", 10, token));
        items.add(plainItem("type", "战利品表类型（默认按 id 推断）", 10, token));
        items.add(plainItem("random_sequence", "随机序列 id（可选）", 10, token));
        return items;
    }

    private static List<Object> dropFieldItems(String token) {
        List<Object> items = new ArrayList<>();
        String[][] fields = {
                {"item", "物品 id"},
                {"tag", "标签 id（# 开头）"},
                {"count", "数量，可写 2..5"},
                {"chance", "概率 0..1"},
                {"weight", "权重（同池多项时）"},
                {"fortune", "时运加成"},
                {"smelt", "掉落时熔炼（silk_touch 同原版）"},
                {"expand", "展开为多个条目"},
                {"silk_touch_only", "只在精准采集时掉落"},
                {"no_silk_touch", "精准采集时不掉落"},
                {"explosion_decay", "爆炸损耗"},
                {"conditions", "原版条件"},
        };
        for (String[] field : fields) {
            if (!matchesToken(field[0], token)) {
                continue;
            }
            Map<String, Object> item = plainItem(field[0], field[1], 10, token);
            item.put("insertText", field[0] + ": ");
            items.add(item);
        }
        return items;
    }

    private static int directiveIndent(List<String> lines, int line) {
        for (int i = line; i >= 0; i--) {
            if (indentLength(lines, i) == 0) {
                return 0;
            }
        }
        return 0;
    }

    private static int indentLength(List<String> lines, int line) {
        if (line < 0 || line >= lines.size()) {
            return 0;
        }
        String text = lines.get(line);
        int count = 0;
        while (count < text.length() && text.charAt(count) == ' ') {
            count++;
        }
        return count;
    }

    private static List<Object> tagIdItems(String kind, String token) {
        var snapshot = com.uniyaml.core.registry.RegistrySnapshot.INSTANCE;
        java.util.Set<String> tags = switch (kind) {
            case "item" -> snapshot.itemTags();
            case "block" -> snapshot.blockTags();
            default -> java.util.Set.of();
        };
        List<Object> items = new ArrayList<>();
        for (String tag : new java.util.TreeSet<>(tags)) {
            if (!matchesToken(tag, token)) {
                continue;
            }
            items.add(plainItem(tag + ":", "已有标签", 12, token));
        }
        return items;
    }

    private static List<Object> effectItems(String token) {
        var ids = com.uniyaml.core.registry.UniverseSnapshot.INSTANCE.ids("effect");
        if (ids == null || ids.isEmpty()) {
            return null;
        }
        List<Object> items = new ArrayList<>();
        for (String id : new java.util.TreeSet<>(ids)) {
            if (!matchesToken(id, token)) {
                continue;
            }
            items.add(plainItem(id, "状态效果", 12, token));
        }
        return items;
    }

    private static Map<String, Object> plainItem(String label, String detail, int kind, String token) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("label", label);
        item.put("kind", kind);
        item.put("detail", LspText.detail(detail));
        item.put("filterText", label.replace(":", ""));
        item.put("sortText", label);
        item.put("insertText", label);
        if (!token.isEmpty()) {
            item.put("textEdit", Map.of(
                    "newText", label,
                    "range", currentWordRange(token)));
        }
        return item;
    }

    private static String valueToken(String prefix) {
        String text = prefix.trim();
        int marker = text.lastIndexOf(": ");
        if (marker >= 0) {
            text = text.substring(marker + 2).trim();
        } else if (text.endsWith(":")) {
            text = "";
        }
        text = text.replaceAll("[}\\],]+$", "").trim();
        text = text.replaceAll("^[\\[{(]+", "").trim();
        return stripHash(text.replaceAll("^[\"']", "").replaceAll("[\"']$", ""));
    }

    private static String listToken(String prefix) {
        String text = prefix.trim();
        if (text.startsWith("- ")) {
            text = text.substring(2).trim();
        }
        return valueToken(text);
    }

    private static String stripHash(String token) {
        return token.startsWith("#") ? token.substring(1) : token;
    }

    private static boolean matchesToken(String candidate, String token) {
        return token.isEmpty() || candidate.toLowerCase(java.util.Locale.ROOT)
                .contains(token.toLowerCase(java.util.Locale.ROOT));
    }

    private static Map<String, Object> currentWordRange(String token) {
        Map<String, Object> start = Map.of("line", 0, "character", 0);
        Map<String, Object> end = Map.of("line", 0, "character", token.length());
        return Map.of("start", start, "end", end);
    }

    private static List<Object> typeItems() {
        List<Object> items = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (RecipeType type : RecipeSchemas.all()) {
            seen.add(type.id());
            items.add(typeItem(type.id(), L10n.tr("内置 · ", "built-in · ") + type.fields().size() + L10n.tr(" 字段", " fields")));
        }
        ContractLibrary.INSTANCE.all().forEach((id, entry) -> {
            if (seen.add(id)) {
                items.add(typeItem(id, (entry.reliable() ? L10n.tr("契约 · ", "contract · ") : L10n.tr("契约（未验证）· ", "contract (unverified) · "))
                        + entry.fields().size() + " 字段"));
            }
        });
        return items;
    }

    private static Object typeItem(String id, String detail) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("label", id);
        item.put("kind", 12);
        item.put("detail", LspText.detail(detail));
        item.put("sortText", "0" + id);
        item.put("filterText", id);
        item.put("documentation", Map.of("kind", "markdown", "value",
                com.uniyaml.core.recipe.RecipeTemplateGenerator.documentation(id)));
        return item;
    }

    private static List<Object> templateItems(Doc doc, Path workspaceRoot) {
        Set<String> names = new TreeSet<>(templateNames(doc.text(), doc.path()));
        for (Map.Entry<String, String> entry : documentTexts().entrySet()) {
            if (!entry.getKey().equals(doc.uri)) {
                names.addAll(templateNames(entry.getValue(), null));
            }
        }
        if (names.isEmpty() && workspaceRoot != null) {
            names.addAll(workspaceTemplateNames(workspaceRoot));
        }
        List<Object> items = new ArrayList<>();
        for (String name : names) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("label", name);
            item.put("kind", 12);
            item.put("detail", "模板");
            items.add(item);
        }
        return items;
    }

    private static List<Object> fieldItems(List<String> lines, int typeIndex, String type) {
        String typeIndent = indentOf(lines.get(typeIndex));
        Set<String> present = new LinkedHashSet<>();
        for (int i = typeIndex + 1; i < lines.size(); i++) {
            String text = lines.get(i);
            if (text.trim().isEmpty()) {
                continue;
            }
            String indent = indentOf(text);
            if (indent.length() <= typeIndent.length()) {
                break;
            }
            String key = keyOf(text);
            if (!key.isEmpty()) {
                present.add(key);
            }
        }

        List<Object> items = new ArrayList<>();
        Optional<RecipeType> builtin = RecipeSchemas.all().stream()
                .filter(candidate -> candidate.id().equals(type))
                .findFirst();
        if (builtin.isPresent()) {
            for (RecipeField field : builtin.get().fields()) {
                if (present.contains(field.name())) {
                    continue;
                }
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("label", field.name());
                item.put("kind", 5);
                item.put("detail", (field.required() ? L10n.tr("必填", "required") : L10n.tr("可选", "optional"))
                        + " · " + field.kind().name().toLowerCase(java.util.Locale.ROOT));
                StringBuilder docText = new StringBuilder(field.doc());
                if (!field.enumValues().isEmpty()) {
                    docText.append("\n\n可选值: ").append(String.join(", ", field.enumValues()));
                }
                item.put("documentation", Map.of("kind", "markdown",
                        "value", docText.toString()));
                items.add(item);
            }
        }
        ContractLibrary.INSTANCE.get(type).ifPresent(contract -> {
            for (ContractLibrary.Field field : contract.fields()) {
                if (present.contains(field.name())) {
                    return;
                }
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("label", field.name());
                item.put("kind", 5);
                item.put("detail", (field.required() ? L10n.tr("必填", "required") : L10n.tr("可选", "optional"))
                        + " · " + field.shape().name().toLowerCase(java.util.Locale.ROOT));
                StringBuilder docText = new StringBuilder("契约字段");
                if (!field.elementKeys().isEmpty()) {
                    docText.append("\n\n元素可用键: ")
                            .append(String.join(", ", field.elementKeys()));
                }
                item.put("documentation", Map.of("kind", "markdown",
                        "value", docText.toString()));
                items.add(item);
            }
        });
        return items;
    }


    private static final Pattern COMPOSE_PATH = Pattern.compile(
            "^\\s*(?:[A-Za-z0-9_.-]+\\s*:\\s*)?(!include\\s+|(?:-\\s+)?extends\\s*:\\s*)([\"']?)([^\"'\\s]*)$");
    private static final Pattern VAR_TAIL = Pattern.compile(
            ".*(?:\\$\\{|\\{\\{\\s*)([A-Za-z0-9_.-]*)$");

    private static List<Object> compositionItems(Doc doc, String prefix) {
        Matcher path = COMPOSE_PATH.matcher(prefix);
        if (path.matches()) {
            return includeFileItems(doc, path.group(3));
        }
        Matcher var = VAR_TAIL.matcher(prefix);
        if (var.matches()) {
            String token = var.group(1);
            List<Object> items = new ArrayList<>();
            List<Object> functions = functionItems(token);
            if (functions != null) {
                items.addAll(functions);
            }
            List<Object> variables = variableItems(doc, token);
            if (variables != null) {
                items.addAll(variables);
            }
            return items.isEmpty() ? null : items;
        }
        return null;
    }

    /** Compile-time functions, offered right after {@code ${}. */
    private static List<Object> functionItems(String token) {
        List<Object> items = new ArrayList<>();
        for (com.uniyaml.core.function.FunctionSpec spec
                : com.uniyaml.core.function.FunctionRegistry.INSTANCE.all()) {
            if (!matchesToken(spec.name(), token) && !token.isEmpty()) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("label", spec.name() + "(");
            item.put("kind", 3);
            item.put("detail", spec.signature());
            item.put("documentation", Map.of("kind", "markdown",
                    "value", spec.doc() + "\n\n```\n" + spec.signature() + "\n```"));
            StringBuilder snippet = new StringBuilder(spec.name()).append('(');
            int index = 1;
            for (com.uniyaml.core.function.ParamSpec param : spec.params()) {
                if (!param.required()) {
                    continue;
                }
                if (index > 1) {
                    snippet.append(", ");
                }
                snippet.append("${").append(index++).append(':').append(param.name()).append('}');
            }
            snippet.append(')');
            item.put("insertText", snippet.toString());
            item.put("insertTextFormat", 2);
            item.put("filterText", spec.name());
            items.add(item);
        }
        return items.isEmpty() ? null : items;
    }

    private static final Pattern CALL_HOVER = Pattern.compile("\\$\\{\\s*([a-z_][a-z0-9_]*)\\s*\\(");

    /** Hover over the function name inside {@code ${name(...)}}. */
    private static Object functionHover(Doc doc, String text, int character) {
        Matcher matcher = CALL_HOVER.matcher(text);
        while (matcher.find()) {
            if (character < matcher.start(1) || character > matcher.end(1)) {
                continue;
            }
            com.uniyaml.core.function.FunctionSpec spec = com.uniyaml.core.function
                    .FunctionRegistry.INSTANCE.get(matcher.group(1)).orElse(null);
            if (spec == null) {
                return null;
            }
            StringBuilder markdown = new StringBuilder("**").append(spec.signature()).append("**")
                    .append("\n\n").append(spec.doc()).append("\n\n");
            for (com.uniyaml.core.function.ParamSpec param : spec.params()) {
                markdown.append("- `").append(param.name()).append("`: ")
                        .append(param.type().label());
                if (param.type() == com.uniyaml.core.function.ValueType.INT
                        && (param.min() != Integer.MIN_VALUE || param.max() != Integer.MAX_VALUE)) {
                    markdown.append(" ").append(param.min()).append("..").append(param.max());
                }
                if (!param.required()) {
                    markdown.append(L10n.tr("（可选）", " (optional)"));
                }
                markdown.append('\n');
            }
            markdown.append('\n').append(L10n.tr("返回 ", "Returns ")).append(spec.returns().label());
            return Map.of("contents", Map.of("kind", "markdown", "value", markdown.toString()));
        }
        return null;
    }

    private static List<Object> includeFileItems(Doc doc, String token) {
        Path base = doc.path() == null ? null : doc.path().getParent();
        if (base == null || !Files.isDirectory(base)) {
            return null;
        }
        List<Path> files = new ArrayList<>();
        try (var stream = Files.walk(base, 4)) {
            stream.filter(Files::isRegularFile)
                    .filter(file -> file.toString().endsWith(".yaml")
                            || file.toString().endsWith(".yml"))
                    .limit(200)
                    .forEach(files::add);
        } catch (Exception ignored) {
            return null;
        }
        List<Object> items = new ArrayList<>();
        for (Path file : files) {
            String relative = base.relativize(file).toString().replace('\\', '/');
            if (!relative.startsWith(".")) {
                relative = "./" + relative;
            }
            if (!token.isEmpty() && !relative.toLowerCase(Locale.ROOT)
                    .contains(token.toLowerCase(Locale.ROOT))) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("label", relative);
            item.put("kind", 17);
            item.put("detail", "文件 · include");
            item.put("filterText", token + " " + relative);
            item.put("insertText", relative);
            items.add(item);
            if (items.size() >= 60) {
                break;
            }
        }
        return items.isEmpty() ? null : items;
    }

    private static List<Object> variableItems(Doc doc, String token) {
        Map<String, Object> vars = declaredVariables(doc);
        if (vars.isEmpty()) {
            return null;
        }
        List<Object> items = new ArrayList<>();
        for (Map.Entry<String, Object> entry : vars.entrySet()) {
            if (!token.isEmpty() && !entry.getKey().toLowerCase(Locale.ROOT)
                    .startsWith(token.toLowerCase(Locale.ROOT))) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("label", entry.getKey());
            item.put("kind", 6);
            item.put("detail", "变量 = " + String.valueOf(entry.getValue()));
            item.put("filterText", token + " " + entry.getKey());
            item.put("insertText", entry.getKey());
            items.add(item);
        }
        return items.isEmpty() ? null : items;
    }

    static Map<String, Object> declaredVariables(Doc doc) {
        Map<String, Object> vars = new LinkedHashMap<>();
        vars.put("file", doc.path() == null ? "" : String.valueOf(doc.path().getFileName()));
        vars.put("dir", doc.path() == null || doc.path().getParent() == null ? ""
                : doc.path().getParent().toString());
        try {
            var read = YamlReader.read(new SourceFile(doc.path(), doc.text()));
            if (read.root() instanceof YamlMap root) {
                YamlNode raw = root.entry("vars").map(YamlEntry::value).orElse(null);
                if (raw instanceof YamlMap map) {
                    for (YamlEntry field : map.entries()) {
                        vars.put(field.key(), field.value() instanceof YamlScalar scalar
                                ? scalar.value() : "<映射/列表>");
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return vars;
    }

    static Object[] variableAt(String text, int character) {
        Matcher matcher = Pattern.compile(
                "\\$\\{([A-Za-z_][A-Za-z0-9_.-]*)(?::-([^}]*))?\\}"
                        + "|\\{\\{\\s*([A-Za-z_][A-Za-z0-9_.-]*)"
                        + "(?:\\s*\\|\\s*default\\([^)]*\\))?\\s*\\}\\}")
                .matcher(text);
        while (matcher.find()) {
            if (character >= matcher.start() && character <= matcher.end()) {
                String name = matcher.group(1) != null ? matcher.group(1) : matcher.group(3);
                return new Object[]{name, matcher.start(), matcher.end()};
            }
        }
        return null;
    }

    private static Object compositionHover(Doc doc, String text, int character) {
        Object[] variable = variableAt(text, character);
        if (variable != null) {
            String name = String.valueOf(variable[0]);
            Object value = declaredVariables(doc).get(name);
            String markdown = value == null
                    ? "**" + name + "** — 未定义变量"
                    : "**" + name + "** = `" + value + "`\n\n来自 `vars:` 或内置变量";
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("contents", Map.of("kind", "markdown", "value", markdown));
            return result;
        }
        Matcher include = Pattern.compile(
                        "^\\s*(!include\\s+|(?:-\\s+)?extends\\s*:\\s*)([\"']?)([^\"'\\s]+)")
                .matcher(text);
        if (include.find() && character >= include.start(3) && character <= include.end(3)) {
            Path resolved = resolveCompositionPath(doc.path(), include.group(3));
            String markdown = "**" + include.group(1).trim() + "** `" + include.group(3) + "`\n\n"
                    + (resolved == null ? "文件不存在" : "→ `" + resolved + "`");
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("contents", Map.of("kind", "markdown", "value", markdown));
            return result;
        }
        return null;
    }

    static Path resolveCompositionPath(Path from, String target) {
        if (target == null || target.isBlank() || from == null || from.getParent() == null) {
            return null;
        }
        Path candidate = from.getParent().resolve(target).normalize();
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

    public static Object hover(Doc doc, int line, int character, Path workspaceRoot) {
        List<String> lines = doc.lines();
        if (line < 0 || line >= lines.size()) {
            return null;
        }
        String text = lines.get(line);
        Object recipeInfo = RecipeInfo.hover(doc, line, character);
        if (recipeInfo != null) {
            return recipeInfo;
        }
        Object compositionHover = compositionHover(doc, text, character);
        if (compositionHover != null) {
            return compositionHover;
        }
        Object functionHover = functionHover(doc, text, character);
        if (functionHover != null) {
            return functionHover;
        }
        String token = tokenAt(text, character);
        if (token.isEmpty()) {
            return null;
        }

        java.util.List<com.uniyaml.lsp.WorkspaceIndex.Declaration> declarations =
                com.uniyaml.lsp.WorkspaceIndex.INSTANCE.declarations(token);
        if (!declarations.isEmpty()) {
            com.uniyaml.lsp.WorkspaceIndex.Declaration first = declarations.get(0);
            String label = switch (first.kind()) {
                case "recipe" -> L10n.tr("配方", "Recipe");
                case "item" -> L10n.tr("物品", "Item");
                case "block" -> L10n.tr("方块", "Block");
                case "advancement" -> L10n.tr("进度", "Advancement");
                case "loot_table" -> L10n.tr("战利品表", "Loot table");
                case "tag" -> L10n.tr("标签", "Tag");
                default -> first.kind();
            };
            String value = "**" + token + "** — " + label + L10n.tr("\n\n声明于 `", "\n\nDeclared in `")
                    + first.file().getFileName() + ":" + first.keySpan().startLine() + "`";
            if (declarations.size() > 1) {
                value += L10n.tr("\n\n还有 ", "\n\nAlso ") + (declarations.size() - 1) + L10n.tr(" 处同名声明（VSCode 会提示重复）", " more declaration(s) of this id");
            }
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("contents", Map.of("kind", "markdown", "value", value));
            result.put("range", range(line, tokenStart(text, character), line,
                    tokenStart(text, character) + token.length()));
            return result;
        }

        if (com.uniyaml.core.registry.RegistrySnapshot.INSTANCE.loaded()) {
            var registry = com.uniyaml.core.registry.RegistrySnapshot.INSTANCE;
            String markdown = null;
            if (registry.hasItem(token)) {
                markdown = "**" + token + "** — 物品";
            } else if (registry.hasBlock(token)) {
                markdown = "**" + token + "** — 方块";
            } else if (registry.hasFluid(token)) {
                markdown = "**" + token + "** — 流体";
            }
            if (markdown != null) {
                String name = com.uniyaml.core.registry.ItemNames.INSTANCE.nameOf(token);
                if (name != null && !name.isBlank() && !name.equals(token)) {
                    markdown += "\n\n本地化名：`" + name + "`";
                }
                markdown += itemUsage(token);
                Map<String, Object> result = new LinkedHashMap<>();
                result.put("contents", Map.of("kind", "markdown", "value", markdown));
                result.put("range", range(line, tokenStart(text, character), line,
                        tokenStart(text, character) + token.length()));
                return result;
            }
            boolean itemTag = registry.hasItemTag(token);
            boolean blockTag = registry.hasBlockTag(token);
            if (itemTag || blockTag) {
                List<String> members = itemTag ? registry.tagItems(token) : registry.tagBlocks(token);
                StringBuilder value = new StringBuilder("**").append(token).append("** — ")
                        .append(itemTag ? "物品标签" : "方块标签")
                        .append("（").append(members.size()).append(" 项）");
                if (!members.isEmpty()) {
                    value.append("\n\n");
                    for (int i = 0; i < Math.min(12, members.size()); i++) {
                        value.append("- `").append(members.get(i)).append("`\n");
                    }
                    if (members.size() > 12) {
                        value.append("- … 还有 ").append(members.size() - 12).append(" 项");
                    }
                }
                Map<String, Object> result = new LinkedHashMap<>();
                result.put("contents", Map.of("kind", "markdown", "value", value.toString()));
                result.put("range", range(line, tokenStart(text, character), line,
                        tokenStart(text, character) + token.length()));
                return result;
            }
        }
        String markdown = null;
        var directive = DirectiveRegistry.builtin().get(token);
        if (directive.isPresent()) {
            markdown = "**" + token + "** — " + directive.get().kind().label()
                    + " · " + Phase.of(token).label() + "\n\n" + directive.get().doc();
            if (!directive.get().example().isBlank()) {
                markdown += "\n\n```yaml\n" + directive.get().example() + "\n```";
            }
        }

        if (markdown == null && isTemplateReference(text, token)) {
            var location = findTemplateLocation(doc, token, workspaceRoot);
            markdown = location == null
                    ? "模板 `" + token + "`（未找到定义）"
                    : "模板 `" + token + "`，定义于 " + location.label();
        }

        if (markdown == null) {
            int typeIndex = enclosingTypeIndex(lines, line);
            if (typeIndex >= 0) {
                String type = valueOf(lines.get(typeIndex), "type");
                markdown = fieldHover(type, token);
            }
        }

        if (markdown == null) {
            Optional<RecipeType> type = RecipeSchemas.all().stream()
                    .filter(candidate -> candidate.id().equals(token))
                    .findFirst();
            if (type.isPresent()) {
                markdown = typeHover(type.get());
            }
        }

        if (markdown == null) {
            ContractLibrary.INSTANCE.get(token).ifPresent(contract -> {
                // Type hover is handled above; this is the fallback.
            });
            if (ContractLibrary.INSTANCE.get(token).isPresent()) {
                markdown = contractHover(ContractLibrary.INSTANCE.get(token).orElseThrow());
            }
        }

        if (markdown == null) {
            return null;
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("contents", Map.of("kind", "markdown", "value", markdown));
        result.put("range", range(line, tokenStart(text, character), line,
                tokenStart(text, character) + token.length()));
        return result;
    }

    private static String itemUsage(String item) {
        StringBuilder text = new StringBuilder();
        var baseline = com.uniyaml.core.topology.TopologyBaseline.INSTANCE;
        if (baseline.loaded()) {
            List<String> produced = new ArrayList<>();
            List<String> used = new ArrayList<>();
            for (var entry : baseline.entries()) {
                if (entry.outputs().contains(item)) {
                    produced.add(entry.id());
                }
                if (entry.inputs().contains(item)) {
                    used.add(entry.id());
                }
            }
            appendRecipes(text, "产出配方", produced);
            appendRecipes(text, "使用配方", used);
        }
        List<String> tags = com.uniyaml.core.registry.RegistrySnapshot.INSTANCE
                .itemTagsContaining(item);
        if (!tags.isEmpty()) {
            char tick = (char) 96;
            text.append("\n\n所属标签：").append(tags.size()).append(" 个\n");
            for (int i = 0; i < Math.min(6, tags.size()); i++) {
                text.append("- ").append(tick).append('#').append(tags.get(i)).append(tick)
                        .append('\n');
            }
            if (tags.size() > 6) {
                text.append("- … 还有 ").append(tags.size() - 6).append(" 个");
            }
        }
        return text.toString();
    }

    private static void appendRecipes(StringBuilder text, String label, List<String> ids) {
        if (ids.isEmpty()) {
            return;
        }
        char tick = (char) 96;
        text.append("\n\n").append(label).append("：").append(ids.size()).append(" 条\n");
        for (int i = 0; i < Math.min(5, ids.size()); i++) {
            text.append("- ").append(tick).append(ids.get(i)).append(tick).append('\n');
        }
        if (ids.size() > 5) {
            text.append("- … 还有 ").append(ids.size() - 5).append(" 条");
        }
    }
    private static String fieldHover(String type, String token) {
        Optional<RecipeType> builtin = RecipeSchemas.all().stream()
                .filter(candidate -> candidate.id().equals(type))
                .findFirst();
        if (builtin.isPresent()) {
            for (RecipeField field : builtin.get().fields()) {
                if (field.name().equals(token)) {
                    StringBuilder text = new StringBuilder("**" + token + "** · ");
                    text.append(field.required() ? L10n.tr("必填", "required") : L10n.tr("可选", "optional"))
                            .append(" · ")
                            .append(field.kind().name().toLowerCase(java.util.Locale.ROOT));
                    text.append("\n\n").append(field.doc());
                    if (!field.enumValues().isEmpty()) {
                        text.append("\n\n可选值: ").append(String.join(", ", field.enumValues()));
                    }
                    return text.toString();
                }
            }
        }
        return ContractLibrary.INSTANCE.get(type)
                .flatMap(contract -> contract.field(token))
                .map(field -> {
                    StringBuilder text = new StringBuilder("**" + token + "** · ");
                    text.append(field.required() ? L10n.tr("必填", "required") : L10n.tr("可选", "optional"))
                            .append(" · ")
                            .append(field.shape().name().toLowerCase(java.util.Locale.ROOT));
                    text.append("\n\n契约字段（自动探测）");
                    if (!field.elementKeys().isEmpty()) {
                        text.append("\n\n元素可用键: ")
                                .append(String.join(", ", field.elementKeys()));
                    }
                    return text.toString();
                })
                .orElse(null);
    }

    private static String typeHover(RecipeType type) {
        StringBuilder text = new StringBuilder("**" + type.id() + "** · " + L10n.tr("内置配方类型", "built-in recipe type") + "\n\n");
        for (RecipeField field : type.fields()) {
            text.append("- `").append(field.name()).append("` ")
                    .append(field.required() ? L10n.tr(L10n.tr("（必填）", "(required)"), "(required)") : L10n.tr(L10n.tr("（可选）", "(optional)"), "(optional)"))
                    .append("\n");
        }
        return text.toString();
    }

    private static String contractHover(ContractLibrary.Entry entry) {
        StringBuilder text = new StringBuilder("**" + entry.typeId() + "** · " + L10n.tr("契约类型", "contract type") + "\n\n");
        text.append(entry.coverage()).append("\n\n");
        if (!entry.reliable()) {
            text.append("> ⚠ " + L10n.tr("未验证契约：只用于补全，不会据此报错（探针：", "unverified contract: completion only, never reported as an error (probe: "))
                    .append(entry.notes().isEmpty() ? L10n.tr("没有 codec 验证样例", "no codec-verified samples") : String.join(L10n.tr("；", "; "), entry.notes()))
                    .append(L10n.tr("）\n\n", ")\n\n"));
        }
        for (ContractLibrary.Field field : entry.fields()) {
            text.append("- `").append(field.name()).append("` ")
                    .append(field.required() ? L10n.tr(L10n.tr("（必填）", "(required)"), "(required)") : L10n.tr(L10n.tr("（可选）", "(optional)"), "(optional)"))
                    .append("\n");
        }
        java.util.List<String> uncovered = entry.uncoveredFields();
        if (!uncovered.isEmpty()) {
            text.append(L10n.tr("\n真实样本里观察到、但契约没收录：", "\nObserved in real samples but missing from the contract: "))
                    .append(String.join(", ", uncovered))
                    .append("（可能被探针漏掉，写入数据包时仍原样透传）");
        }
        return text.toString();
    }


    public record Location(String label, String uri, Map<String, Object> range) {
    }

    private static List<Object> compositionDefinition(Doc doc, String text, int character) {
        Object[] variable = variableAt(text, character);
        if (variable != null) {
            String name = String.valueOf(variable[0]);
            try {
                var read = YamlReader.read(new SourceFile(doc.path(), doc.text()));
                if (read.root() instanceof YamlMap root) {
                    YamlNode raw = root.entry("vars").map(YamlEntry::value).orElse(null);
                    if (raw instanceof YamlMap vars) {
                        for (YamlEntry entry : vars.entries()) {
                            if (entry.key().equals(name)) {
                                return List.of(location(doc.path(), entry.keySpan()));
                            }
                        }
                    }
                }
            } catch (Exception ignored) {
                return List.of();
            }
            return List.of();
        }
        Matcher include = Pattern.compile(
                        "^\\s*(!include\\s+|(?:-\\s+)?extends\\s*:\\s*)([\"']?)([^\"'\\s]+)")
                .matcher(text);
        if (include.find() && character >= include.start(3) && character <= include.end(3)) {
            Path resolved = resolveCompositionPath(doc.path(), include.group(3));
            if (resolved != null) {
                return List.of(location(resolved, SourceSpan.point(resolved, 1, 1)));
            }
        }
        return List.of();
    }

    private static Map<String, Object> location(Path file, SourceSpan span) {
        Map<String, Object> start = new LinkedHashMap<>();
        start.put("line", Math.max(0, span.startLine() - 1));
        start.put("character", Math.max(0, span.startColumn() - 1));
        Map<String, Object> end = new LinkedHashMap<>();
        end.put("line", Math.max(0, span.endLine() - 1));
        end.put("character", Math.max(0, span.endColumn() - 1));
        Map<String, Object> range = new LinkedHashMap<>();
        range.put("start", start);
        range.put("end", end);
        Map<String, Object> location = new LinkedHashMap<>();
        location.put("uri", file.toUri().toString());
        location.put("range", range);
        return location;
    }

    public static List<Object> definition(Doc doc, int line, int character, Path workspaceRoot) {
        List<String> lines = doc.lines();
        if (line < 0 || line >= lines.size()) {
            return List.of();
        }
        String text = lines.get(line);
        List<Object> composition = compositionDefinition(doc, text, character);
        if (!composition.isEmpty()) {
            return composition;
        }
        List<String> names = templateReferenceNames(text);
        if (names.isEmpty()) {
            return List.of();
        }

        List<Object> locations = new ArrayList<>();
        for (String name : names) {
            Location location = findTemplateLocation(doc, name, workspaceRoot);
            if (location == null) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("uri", location.uri());
            item.put("range", location.range());
            locations.add(item);
        }
        return locations;
    }

    private static Location findTemplateLocation(Doc doc, String name, Path workspaceRoot) {
        Location inCurrent = templateLocation(doc.text(), doc.uri(), name);
        if (inCurrent != null) {
            return inCurrent;
        }
        for (Map.Entry<String, String> entry : documentTexts().entrySet()) {
            if (entry.getKey().equals(doc.uri)) {
                continue;
            }
            Location location = templateLocation(entry.getValue(), entry.getKey(), name);
            if (location != null) {
                return location;
            }
        }
        if (workspaceRoot != null) {
            return workspaceTemplateLocation(workspaceRoot, name);
        }
        return null;
    }

    private static Location templateLocation(String text, String uri, String name) {
        try {
            var read = YamlReader.read(new SourceFile(Path.of("hover.yaml"), text));
            if (!(read.root() instanceof YamlMap root)) {
                return null;
            }
            YamlEntry definitions = root.entry("_templates").orElse(null);
            if (definitions == null || !(definitions.value() instanceof YamlMap map)) {
                return null;
            }
            for (YamlEntry entry : map.entries()) {
                if (entry.key().equals(name)) {
                    SourceSpan span = entry.keySpan();
                    return new Location(span.shortLocation(), uri,
                            range(span.startLine() - 1, span.startColumn() - 1,
                                    span.endLine() - 1, span.endColumn() - 1));
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private static Location workspaceTemplateLocation(Path workspaceRoot, String name) {
        Path scripts = workspaceRoot.resolve("config/uniyaml/scripts");
        if (!Files.isDirectory(scripts)) {
            return null;
        }
        try (var walk = Files.walk(scripts)) {
            for (Path file : walk.filter(Files::isRegularFile)
                    .filter(path -> {
                        String nameLower = path.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
                        return nameLower.endsWith(".yaml") || nameLower.endsWith(".yml");
                    }).limit(500).toList()) {
                String text = Files.readString(file, StandardCharsets.UTF_8);
                String uri = file.toUri().toString();
                Location location = templateLocation(text, uri, name);
                if (location != null) {
                    return location;
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private static Set<String> workspaceTemplateNames(Path workspaceRoot) {
        Set<String> names = new TreeSet<>();
        Path scripts = workspaceRoot.resolve("config/uniyaml/scripts");
        if (!Files.isDirectory(scripts)) {
            return names;
        }
        try (var walk = Files.walk(scripts)) {
            for (Path file : walk.filter(Files::isRegularFile).limit(500).toList()) {
                String nameLower = file.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
                if (!nameLower.endsWith(".yaml") && !nameLower.endsWith(".yml")) {
                    continue;
                }
                names.addAll(templateNames(Files.readString(file, StandardCharsets.UTF_8), file));
            }
        } catch (Exception ignored) {
        }
        return names;
    }

    public static Set<String> templateNames(String text, Path path) {
        Set<String> names = new TreeSet<>();
        try {
            var read = YamlReader.read(new SourceFile(path == null ? Path.of("doc.yaml") : path, text));
            if (read.root() instanceof YamlMap root) {
                YamlEntry definitions = root.entry("_templates").orElse(null);
                if (definitions != null && definitions.value() instanceof YamlMap map) {
                    map.entries().forEach(entry -> names.add(entry.key()));
                }
            }
        } catch (Exception ignored) {
        }
        return names;
    }


    private static Map<String, String> documentTexts() {
        return LspDocuments.ALL;
    }

    static String tokenAt(String line, int character) {
        int index = Math.min(character, line.length());
        int start = index;
        while (start > 0 && isTokenChar(line.charAt(start - 1))) {
            start--;
        }
        int end = index;
        while (end < line.length() && isTokenChar(line.charAt(end))) {
            end++;
        }
        while (end > start && line.charAt(end - 1) == ':') {
            end--;
        }
        while (end > start && (line.charAt(end - 1) == '}' || line.charAt(end - 1) == '{')) {
            end--;
        }
        return line.substring(start, end);
    }

    static int tokenStart(String line, int character) {
        int index = Math.min(character, line.length());
        int start = index;
        while (start > 0 && isTokenChar(line.charAt(start - 1))) {
            start--;
        }
        return start;
    }

    private static boolean isTokenChar(char c) {
        return Character.isLetterOrDigit(c) || c == '_' || c == ':' || c == '.' || c == '/'
                || c == '#' || c == '-' || c == '$' || c == '{' || c == '}';
    }

    private static String indentOf(String line) {
        int index = 0;
        while (index < line.length() && line.charAt(index) == ' ') {
            index++;
        }
        return line.substring(0, index);
    }

    private static int contextIndent(List<String> lines, int line) {
        String current = line >= 0 && line < lines.size() ? lines.get(line) : "";
        int indent = indentOf(current).length();
        if (!current.trim().isEmpty()) {
            return indent;
        }
        for (int i = line + 1; i < lines.size(); i++) {
            String next = lines.get(i);
            if (next.trim().isEmpty() || next.trim().startsWith("#")) {
                continue;
            }
            if (indentOf(next).isEmpty()) {
                return 0;
            }
            break;
        }
        for (int i = line - 1; i >= 0; i--) {
            String text = lines.get(i);
            if (text.trim().isEmpty() || text.trim().startsWith("#")) {
                continue;
            }
            int previous = indentOf(text).length();
            return previous + (text.trim().endsWith(":") ? 2 : 0);
        }
        return indent;
    }

    private static String keyOf(String line) {
        String trimmed = line.trim();
        int colon = trimmed.indexOf(':');
        if (colon <= 0) {
            return "";
        }
        return trimmed.substring(0, colon).trim();
    }

    private static String valueOf(String line, String key) {
        String trimmed = line.trim();
        if (!trimmed.startsWith(key + ":")) {
            return "";
        }
        return trimmed.substring(key.length() + 1).trim();
    }

    private static List<Object> recipeContextItems(List<String> lines, int line, String prefix) {
        int recipesAt = recipesIndex(lines, line);
        if (recipesAt < 0) {
            return null;
        }
        int base = indentOf(lines.get(recipesAt)).length();
        int current = indentOf(lines.get(line)).length();
        if (current <= base) {
            return null;
        }
        if (current == base + 2) {
            return recipeBodyTemplates(base + 2, nextRecipeId(lines));
        }
        int typeAt = typeInRecipe(lines, line, base);
        if (typeAt < 0) {
            return typeItems();
        }
        String type = valueOf(lines.get(typeAt), "type");
        List<Object> fields = fieldItems(lines, typeAt, type);
        Object skeleton = skeletonItem(type, indentOf(lines.get(typeAt)).length(), currentWord(prefix));
        if (skeleton != null) {
            fields.add(0, skeleton);
        }
        return fields;
    }

    private static int typeInRecipe(List<String> lines, int line, int recipeBase) {
        for (int i = line - 1; i >= 0; i--) {
            String candidate = lines.get(i);
            if (candidate.trim().isEmpty()) {
                continue;
            }
            int indent = indentOf(candidate).length();
            if (indent <= recipeBase + 2) {
                return -1;
            }
            if (candidate.trim().startsWith("type:")) {
                return i;
            }
        }
        return -1;
    }
    static int enclosingTypeIndex(List<String> lines, int line) {
        if (line < 0 || line >= lines.size()) {
            return -1;
        }
        int cursorIndent = contextIndent(lines, line);
        for (int i = line - 1; i >= 0; i--) {
            String candidate = lines.get(i);
            if (candidate.trim().isEmpty()) {
                continue;
            }
            String indent = indentOf(candidate);
            if (indent.length() < cursorIndent
                    && !candidate.trim().startsWith("-")
                    && keyOf(candidate).isEmpty()) {
                return -1;
            }
            if (candidate.trim().startsWith("type:")
                    && indent.length() <= cursorIndent) {
                return i;
            }
            if (indent.length() < cursorIndent - 4) {
                return -1;
            }
        }
        return -1;
    }

    private static boolean isTemplateReference(String line, String token) {
        return line.contains("template:") && !token.equals("template")
                && !token.equals("templates");
    }

    private static List<String> templateReferenceNames(String line) {
        List<String> names = new ArrayList<>();
        String trimmed = line.trim();
        if (trimmed.startsWith("template:")) {
            String value = trimmed.substring("template:".length()).trim();
            if (!value.isEmpty() && !value.startsWith("#")) {
                names.add(stripQuotes(value));
            }
        } else if (trimmed.startsWith("templates:")) {
            String value = trimmed.substring("templates:".length()).trim();
            if (value.startsWith("[")) {
                for (String part : value.replace("[", "").replace("]", "").split(",")) {
                    if (!part.trim().isEmpty()) {
                        names.add(stripQuotes(part.trim()));
                    }
                }
            }
        }
        return names;
    }

    private static String stripQuotes(String value) {
        if (value.length() >= 2 && (value.startsWith("\"") && value.endsWith("\"")
                || value.startsWith("'") && value.endsWith("'"))) {
            return value.substring(1, value.length() - 1);
        }
        return value;
    }

    static Map<String, Object> range(int startLine, int startCharacter, int endLine,
                                     int endCharacter) {
        Map<String, Object> start = new LinkedHashMap<>();
        start.put("line", startLine);
        start.put("character", startCharacter);
        Map<String, Object> end = new LinkedHashMap<>();
        end.put("line", endLine);
        end.put("character", endCharacter);
        Map<String, Object> range = new LinkedHashMap<>();
        range.put("start", start);
        range.put("end", end);
        return range;
    }
}
