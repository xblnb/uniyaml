package com.uniyaml.lsp;

/**
 * 补全项 detail / 标签的英文对照（英文环境用）。
 *
 * <p>用显式配对而不是 key 表：这些词本来就是 IDE 的标准说法
 * （Item / Tag / Drops / Rewards / Biome …），配对最直接、看代码就知道两种语言各自是什么。</p>
 */
public final class LspText {

    private static final String[][] DETAIL_EN = {
            {"事件名，例如 player.logged_in", "Event id, e.g. player.logged_in"},
            {"条件表达式列表（可选）", "Condition list (optional)"},
            {"动作列表", "Actions"},
            {"（未接线）", " (not wired)"},
            {"字段", "field"},
            {"可选值", "allowed value"},
            {"标签种类", "tag kind"},
            {"已有标签", "existing tag"},
            {"往标签里加条目", "add entries to the tag"},
            {"整体替换标签内容", "replace the whole tag"},
            {"方块", "Block"},
            {"物品", "Item"},
            {"状态效果", "Mob effect"},
            {"物品 id", "Item id"},
            {"标签 id（# 开头）", "Tag id (starts with #)"},
            {"数量，可写 2..5", "Count, may use 2..5"},
            {"概率 0..1", "Chance, 0..1"},
            {"权重（同池多项时）", "Weight (with multiple entries)"},
            {"时运加成", "Fortune bonus"},
            {"掉落时熔炼（silk_touch 同原版）", "Smelt on drop (silk touch as vanilla)"},
            {"展开为多个条目", "Expand into multiple entries"},
            {"只在精准采集时掉落", "Only with silk touch"},
            {"精准采集时不掉落", "Not with silk touch"},
            {"爆炸损耗", "Explosion decay"},
            {"原版条件", "Vanilla conditions"},
            {"掉落项（每项一条独立池）", "Drops (one pool per entry)"},
            {"完整原版表 JSON（与 drops 二选一）", "Full vanilla table JSON (or use drops)"},
            {"从已有表里移除条目（数据面）", "Remove entries from an existing table"},
            {"替换已有表里的条目", "Replace entries in an existing table"},
            {"池的 rolls", "Pool rolls"},
            {"战利品表类型（默认按 id 推断）", "Loot table type (inferred from id)"},
            {"随机序列 id（可选）", "Random sequence id (optional)"},
            {"已有战利品表", "existing loot table"},
            {"筛选要改写的配方（type/id/output/input/mod）",
                    "Filter to patch (type/id/output/input/mod)"},
            {"替换原料", "Replace inputs"},
            {"替换产物", "Replace outputs"},
            {"配方类型，例如 create:crushing", "Recipe type, e.g. create:crushing"},
            {"配方 id", "Recipe id"},
            {"产物是某个物品的配方", "Recipes producing an item"},
            {"原料含某个物品的配方", "Recipes using an item"},
            {"按模组命名空间过滤", "Filter by mod namespace"},
            {"按模组命名空间", "Filter by mod namespace"},
            {"按配方类型筛选", "Filter by recipe type"},
            {"按配方 id 筛选", "Filter by recipe id"},
            {"产物是某个物品", "Recipes producing this item"},
            {"原料含某个物品", "Recipes using this item"},
            {"允许删成孤儿（默认拒绝）", "Allow orphaned items (denied by default)"},
            {"被替换的物品", "Item to replace"},
            {"替换成什么", "Replacement item"},
            {"显示标题", "Title"},
            {"描述", "Description"},
            {"图标物品", "Icon item"},
            {"背景贴图（仅根进度）", "Background (root advancement only)"},
            {"边框：task/goal/challenge", "Frame: task/goal/challenge"},
            {"是否弹提示", "Show toast"},
            {"是否播报", "Announce to chat"},
            {"是否隐藏", "Hidden"},
            {"父进度 id", "Parent advancement id"},
            {"完成条件", "Criteria"},
            {"条件分组", "Requirements"},
            {"奖励", "Rewards"},
            {"进度", "Advancement"},
            {"矿石方块 id", "Ore block id"},
            {"矿脉大小", "Vein size"},
            {"每区块尝试次数", "Attempts per chunk"},
            {"替换哪些方块", "Blocks to replace"},
            {"高度范围", "Height range"},
            {"允许的生物群系", "Allowed biomes"},
            {"生成阶段", "Generation step"},
            {"暴露在空气中丢弃概率", "Discard chance when exposed"},
            {"生物群系", "Biome"},
            {"断言谓词", "Assertion"},
            {"数据源", "data source"},
            {"数据源（items / tag）", "Data source (items / tag)"},
            {"变量名，载荷里用 ${名} 引用", "Variable name, referenced as ${name} in the payload"},
            {"载荷指令", "Payload directive"},
    };

    private static final String[][] TEMPLATE_EN = {
            {"Create 粉碎", "Create crushing"},
            {"Create 研磨", "Create milling"},
            {"Create 压板", "Create pressing"},
            {"Create 混合", "Create mixing"},
            {"原版无序合成", "Vanilla shapeless"},
            {"原版有序合成（九宫格）", "Vanilla shaped (3x3)"},
            {"原版熔炼", "Vanilla smelting"},
    };

    /** 配方模板的显示名（英文环境）。 */
    public static String templateDisplay(String zh) {
        if (!L10n.english() || zh == null) {
            return zh;
        }
        for (String[] pair : TEMPLATE_EN) {
            if (pair[0].equals(zh)) {
                return pair[1];
            }
        }
        return zh;
    }
    private LspText() {
    }

    /** 英文环境下把 detail 换成对应英文（未收录的原样返回）。 */
    public static String detail(String zh) {
        if (!L10n.english() || zh == null || zh.isEmpty()) {
            return zh;
        }
        for (String[] pair : DETAIL_EN) {
            if (pair[0].equals(zh)) {
                return pair[1];
            }
        }
        return zh;
    }

    /** 后缀片段（拼接用）：{@code （未接线）} → {@code " (not wired)"}。 */
    public static String suffix(String zh) {
        return L10n.english() ? detail(zh) : zh;
    }
}
