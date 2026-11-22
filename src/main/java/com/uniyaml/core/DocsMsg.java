package com.uniyaml.core;

/**
 * UY 诊断消息的中英对照：按<b>片段</b>替换（从长到短），所以既能翻整句，
 * 也能翻"前缀 + 值 + 后缀"这种拼出来的消息。
 *
 * <p>为什么用片段替换而不是逐条改写调用点：诊断消息有几百处、且到处是
 * {@code "配方 `" + id + "` 的字段 `" + name + "`"} 这种拼接；在 {@link Diagnostic}
 * 构造时统一过一遍，新加的消息也会自动受益，英文模式不会再漏中文。</p>
 */
public final class DocsMsg {

    /** 片段对：{zh, en}。按字符串长度从长到短匹配，避免短片段吃掉长片段。 */
    private static final String[][] PAIRS = {
            // ---- 通用 ----
            {"UniYAML 已加载", "UniYAML loaded"},
            {"启动检查", "startup check"},
            {"红宝石块", "Ruby Block"},
            {"红宝石", "Ruby"},
            {"获得一颗红宝石", "Obtain a ruby"},
            {"血量告急", "Low health"},
            {"删除配方 `", "Deleting recipe `"},
            {"` 后，这些物品失去唯一配方来源: ", "` removes the only recipe source for: "},
            {"后，这些物品失去唯一配方来源: ", " removes the only recipe source for: "},
            {"删除", "Delete "},
            {"新增配方形成了循环依赖", "New recipes introduce a circular dependency"},
            {"字段 `", "Field `"},
            {"期望string", "expects string"},
            {"期望integer", "expects integer"},
            {"期望decimal", "expects decimal"},
            {"期望boolean", "expects boolean"},
            {"期望list", "expects a list"},
            {"期望map", "expects a map"},
            {"没加引号的值会被 YAML 解析成数字/布尔；要当字符串用就加引号",
                    "Unquoted values are parsed as numbers/booleans by YAML; quote them to keep a string"},
            {"指令 `", "Directive `"},
            {"期望整数，实际是", "expected an integer, got "},
            {"期望小数，实际是", "expected a decimal, got "},
            {"期望布尔值，实际是", "expected a boolean, got "},
            {"期望列表，实际是", "expected a list, got "},
            {"期望映射，实际是", "expected a map, got "},
            {"期望字符串，实际是", "expected a string, got "},
            {"` 需要注册表快照", "` needs the registry snapshot"},
            {"未知指令 `", "Unknown directive `"},
            {"` 没有字段 `", "` has no field `"},
            {"必填字段: ", "Required fields: "},
            {"` 需要注册表快照（先启动一次服务端）",
                    "` needs the registry snapshot (start a server once)"},
            {"提示: ", "Hint: "},
            {"字段名拼错了", "field name is misspelled"},
            {"提示: ", "Hint: "},
            {"可用指令: ", "Available directives: "},
            {"可用字段: ", "Available fields: "},
            {"该类型可用字段: ", "Fields available for this type: "},
            {"该类型必填字段: ", "Required fields for this type: "},
            {"该类型的契约字段: ", "Contract fields for this type: "},
            {"内置类型: ", "Built-in types: "},
            {"契约字段: ", "Contract fields: "},
            {"契约里没有字段 `", "The contract has no field `"},
            {"，已忽略", "`, ignored"},
            {"你是不是想写 `", "Did you mean `"},
            {"字段不存在", "field does not exist"},
            {"元素键不允许", "element key is not allowed"},
            {"可选: ", "Allowed: "},
            {"例如 ", "e.g. "},
            {"例如：", "e.g.:"},

            // ---- 配方 ----
            {"配方 id `", "Recipe id `"},
            {"配方类型 `", "Recipe type `"},
            {"配方 `", "Recipe `"},
            {"` 不合法", "` is not valid"},
            {"格式为 namespace:path，全小写，例如 uniyaml:ruby_block",
                    "Format is namespace:path, lower-case, e.g. uniyaml:ruby_block"},
            {"` 期望映射（type + 字段），实际是", "` expects a map (type + fields), got "},
            {"` 用 `assembly:` 时不能再写其它字段",
                    "` cannot have other fields when `assembly:` is used"},
            {"`assembly` 会展开成 create:sequenced_assembly 的完整 JSON",
                    "`assembly` expands into the full create:sequenced_assembly JSON"},
            {"` 缺少必填字段 `type`", "` is missing required field `type`"},
            {"例如 type: minecraft:crafting_shaped", "e.g. type: minecraft:crafting_shaped"},
            {"` 的 type 期望字符串，实际是", "` has a non-string type: "},
            {"` 未收录，字段不做校验，原样写入数据包",
                    "` is not in the schema; fields are not validated and written as-is"},
            {" 个；给这个类型生成契约: 服务端执行 /uniyaml probe ",
                    " types; generate a contract for it on the server with /uniyaml probe "},
            {"` 的字段 `", "` field `"},
            {"` 缺少必填字段 `", "` is missing required field `"},
            {"` 缺少契约要求的必填字段 `", "` is missing a contract-required field `"},
            {"` 的九宫格必须是 1–3 行，每行 1–3 个字符",
                    "` grid must be 1-3 rows of 1-3 characters"},
            {"` 的 pattern 使用了未定义的符号: ", "` pattern uses undefined symbols: "},
            {"key 里已定义: ", "Defined in key: "},
            {"` 的类型没有字段 `", "` has no field named `"},
            {"` 的 pattern 期望字符串，实际是", "` pattern expects a string, got "},
            {"` 的 `", "` "},
            {"` 期望字符串，实际是", "` expects a string, got "},
            {"期望字符串，实际是", "Expected a string, got "},
            {"` 形状与契约不符", "` does not match the contract shape"},
            {"` 的元素里有 `", "` has element `"},
            {"`，不在契约允许的键里", "`, which is not allowed by the contract"},
            {"该字段元素可用键: ", "Allowed element keys: "},
            {"取值 `", "Value `"},
            {"` 不合法", "` is not valid"},
            {"不能同时写 item 和 tag", "Cannot use both item and tag"},
            {"原料映射必须包含 `item` 或 `tag`，实际键: ",
                    "An ingredient map must have `item` or `tag`; found keys: "},
            {"自定义原料需要 type 字段", "Custom ingredients need a type field"},
            {"期望原料（字符串 / {item|tag} / 数组），实际是",
                    "Expected an ingredient (string / {item|tag} / array), got "},
            {"原料数量应为 1~9 个，实际 ", "Ingredient count must be 1-9, got "},
            {"缺少 `id`（物品 id）", "Missing `id` (item id)"},
            {"也可以简写成字符串，例如 ", "A plain string also works, e.g. "},
            {"count 应在 1~99 之间，实际 ", "count must be within 1-99, got "},
            {"期望物品（字符串或映射），实际是", "Expected an item (string or map), got "},
            {"符号 `", "Symbol `"},
            {"` 必须是单个字符", "` must be a single character"},
            {"的每一行", " of every row"},
            {"每行长度应为 1~3，实际 ", "Row length must be 1-3, got "},
            {"行数应为 1~3，实际 ", "Row count must be 1-3, got "},
            {"每行长度必须一致，出现 ", "All rows must have the same length; got "},
            {" 和 ", " and "},
            {"期望 ", "Expected "},
            {"，实际是", ", got "},
            {"空值", "null"},
            {"字符串 `", "string `"},
            {"整数 ", "integer "},
            {"小数 ", "decimal "},
            {"布尔值 ", "boolean "},
            {"列表（", "list ("},
            {" 项）", " items)"},
            {"映射（", "map ("},
            {" 个键）", " keys)"},
            {"九宫格", "grid"},
            {"或 ", " or "},
            {"，", ", "},
            {"个", ""},
    };

    private static final String[][] SORTED = sortByLengthDesc(PAIRS);

    private DocsMsg() {
    }

    private static String[][] sortByLengthDesc(String[][] pairs) {
        String[][] copy = pairs.clone();
        java.util.Arrays.sort(copy, (a, b) -> Integer.compare(b[0].length(), a[0].length()));
        return copy;
    }

    /** 英文环境：把消息里的中文片段换成英文（整句也会命中）；中文环境原样返回。 */
    public static String msg(String text) {
        if (text == null || text.isEmpty() || Docs.lang() == Docs.Lang.ZH) {
            return text;
        }
        String out = text;
        for (String[] pair : SORTED) {
            if (pair[0].length() < 2) {
                continue;
            }
            if (out.contains(pair[0])) {
                out = out.replace(pair[0], pair[1]);
            }
        }
        return out.replaceAll("[ \\t]{2,}", " ").trim();
    }
}
