package com.uniyaml.core;

import java.util.Locale;

/**
 * core 里面向用户的静态文档（指令说明、字段说明、事件/动作说明）的中英对照。
 *
 * <p>为什么在<b>构造期</b>就本地化（各工厂方法调用 {@link #tr}）：这些说明会被 LSP hover、
 * 补全文档、`/uniyaml docs` 和 CLI 同时读取；在源头转一次，所有出口自然一致，
 * 不会出现"编辑器里英文、游戏里中文"。</p>
 *
 * <p>语言优先级：{@code -Duniyaml.lang} → {@code -Duniyaml.lsp.lang} → 系统语言。</p>
 */
public final class Docs {

    public enum Lang {
        EN, ZH
    }

    private static final Lang LANG = detect();

    private static final String[][] PAIRS = {
            // ---- 指令 ----
            {"把一条或一组消息写进日志，用来确认脚本路径与热重载是否生效。",
                    "Write one or more messages to the log to verify the script path and hot reload."},
            {"按级别输出一条带标记的日志，用于排查脚本是否被执行。",
                    "Emit a tagged log line at the given level, to verify the script actually ran."},
            {"标记名，会出现在日志里", "Marker name, shown in the log"},
            {"日志级别，默认 info", "Log level, default info"},
            {"声明配方。键是配方 id（namespace:path），值是配方体：type + 该类型的字段。",
                    "Declare recipes. Keys are recipe ids (namespace:path); values are the body: "
                            + "type + fields of that type."},
            {"移除已有配方（原版或其他 mod 的）。每条条件内字段是「与」，条件之间是「或」。",
                    "Remove existing recipes (vanilla or other mods). Fields in one entry are ANDed; "
                            + "entries are ORed."},
            {"编辑标签（item/block/...）：只支持 add 与 replace；删除单个条目数据包做不到。",
                    "Edit tags (item/block/...): add and replace only; removing a single entry is "
                            + "not possible from a datapack."},
            {"批量改写已有配方：按筛选器匹配，替换输入或产物（数据面实现，不执行代码）。",
                    "Patch existing recipes: match by filter, then replace inputs or outputs "
                            + "(datapack only, no code execution)."},
            {"按数据源批量生成指令：只做 ${变量} / ${变量.path} / ${变量.namespace} 替换，不支持表达式。",
                    "Generate directives from a data source: only ${var} / ${var.path} / "
                            + "${var.namespace} substitution, no expressions."},
            {"声明式健康检查：固定谓词 + 参数，不是表达式语言。",
                    "Declarative checks: fixed predicates plus arguments, not an expression language."},
            {"整体关闭拓扑分析", "Disable topology analysis entirely"},
            {"允许失去唯一来源的物品 id", "Item ids allowed to become orphaned"},
            {"允许的循环（物品 id 列表的列表）", "Allowed cycles (list of item-id lists)"},
            {"拓扑分析的例外：设计上合理的循环、可接受的孤儿产物。",
                    "Exceptions for topology analysis: intentional cycles and acceptable orphans."},
            {"声明物品：生成物品模型、语言文件、物品标签。键是物品 id。",
                    "Declare items: generates the item model, language entries and item tags. "
                            + "Keys are item ids."},
            {"声明方块：生成 blockstate、方块模型、物品模型、语言文件、方块/物品标签。键是方块 id。",
                    "Declare blocks: generates blockstate, block model, item model, language "
                            + "entries, block/item tags. Keys are block ids."},
            {"订阅一个事件：event 是事件名，when 是条件表达式列表，do 是动作列表。",
                    "Subscribe to an event: event is the event id, when is a condition list, "
                            + "do is an action list."},
            {"直接写数据包/资源包 JSON。键是 data/ 或 assets/ 下的路径，值是任意 JSON（可用 YAML 锚点与合并键）。",
                    "Write datapack/resourcepack JSON directly. Keys are paths under data/ or "
                            + "assets/; values are arbitrary JSON (YAML anchors and merge keys allowed)."},
            {"声明进度/成就：title/icon/criteria 简写，编译成原版 advancement JSON。",
                    "Declare advancements: title/icon/criteria shorthand, compiled to vanilla "
                            + "advancement JSON."},
            {"声明战利品表：drops 简写描述掉落，或 table 完整表原样写入。不带 `/` 的 id 视为方块掉落。",
                    "Declare loot tables: drops shorthand, or table to write a full table as-is. "
                            + "An id without `/` is treated as a block drop."},
            {"声明世界生成（目前支持矿石）：一次生成 configured_feature、placed_feature、biome_modifier。改完需重启。",
                    "Declare worldgen (ores only for now): generates configured_feature, "
                            + "placed_feature and biome_modifier. Requires a restart."},

            // ---- 配方字段 ----
            {"1~3 行、每行 1~3 个字符，空格表示空位",
                    "1-3 rows of 1-3 characters; a space means an empty slot"},
            {"字符 -> 原料，例如 {R: uniyaml:ruby}", "Character -> ingredient, e.g. {R: uniyaml:ruby}"},
            {"产物", "Result"},
            {"配方书分组", "Recipe book group"},
            {"配方书分类，默认 misc", "Recipe book category, default misc"},
            {"是否弹出解锁提示，默认 true", "Show the unlock toast, default true"},
            {"原料列表（1~9 个）", "Ingredients (1-9)"},
            {"原料", "Ingredient"},
            {"经验值，默认 0", "Experience, default 0"},
            {"烹饪时间（tick）", "Cooking time (ticks)"},
            {"锻造模板", "Smithing template"},
            {"底材", "Base"},
            {"添加物（注意是单数）", "Addition (singular)"},
            {"添加物", "Addition"},

            // ---- 事件 ----
            {"玩家进入服务器", "Player joins the server"},
            {"玩家名", "Player name"},
            {"当前血量", "Current health"},
            {"经验等级", "Experience level"},
            {"玩家离开服务器", "Player leaves the server"},
            {"玩家死亡（可取消：取消后玩家不会死）",
                    "Player dies (cancellable: cancelling prevents the death)"},
            {"死亡时血量", "Health at death"},
            {"坐标 X", "X coordinate"},
            {"坐标 Y", "Y coordinate"},
            {"坐标 Z", "Z coordinate"},
            {"玩家右键方块", "Player right-clicks a block"},
            {"方块 id", "Block id"},
            {"玩家右键物品", "Player right-clicks an item"},
            {"物品 id", "Item id"},
            {"实体受伤", "Entity takes damage"},
            {"实体类型", "Entity type"},
            {"受伤前血量", "Health before damage"},
            {"每个游戏刻（已定义、暂未接线）", "Every game tick (defined, not wired yet)"},
            {"世界时间", "World time"},
            {"维度 id", "Dimension id"},
            {"服务端启动完成", "Server started"},
            {"玩家发送聊天消息", "Player sends a chat message"},
            {"消息内容", "Message"},
            {"玩家破坏方块", "Player breaks a block"},
            {"玩家放置方块", "Player places a block"},
            {"玩家重生", "Player respawns"},
            {"重生后血量", "Health after respawn"},

            // ---- 动作 ----
            {"不需要复杂上下文", "No complex context needed"},
            {"给玩家发一条聊天消息", "Send a chat message to the player"},
            {"消息文本，支持 & 颜色码", "Message text, & color codes supported"},
            {"给玩家物品", "Give the player an item"},
            {"数量，默认 1", "Count, default 1"},
            {"治疗玩家", "Heal the player"},
            {"治疗量（点）", "Heal amount (points)"},
            {"对玩家造成伤害", "Damage the player"},
            {"伤害量（点）", "Damage amount (points)"},
            {"以玩家身份执行命令", "Run a command as the player"},
            {"不带前导 / 的命令", "Command without the leading /"},
            {"播放音效", "Play a sound"},
            {"音效 id", "Sound id"},
            {"音量，默认 1", "Volume, default 1"},
            {"音调，默认 1", "Pitch, default 1"},
            {"显示标题", "Show a title"},
            {"主标题", "Title"},
            {"副标题", "Subtitle"},
            {"写一条日志（调试事件是否触发）", "Write a log line (debug whether the event fires)"},
            {"日志文本", "Log text"},
            {"给玩家一个状态效果", "Apply a mob effect to the player"},
            {"效果 id，例如 minecraft:speed", "Effect id, e.g. minecraft:speed"},
            {"持续秒数", "Duration in seconds"},
            {"等级，默认 0（I 级）", "Amplifier, default 0 (level I)"},
            {"给玩家经验", "Give the player experience"},
            {"经验点数", "Experience points"},
            {"在指定坐标放置方块", "Place a block at the given position"},
            {"把玩家传送到坐标", "Teleport the player"},
            {"设置持久变量（写入世界存档）", "Set a persistent variable (saved with the world)"},
            {"变量名，例如 heals", "Variable name, e.g. heals"},
            {"数值", "Value"},
            {"给持久变量加一个增量", "Add a delta to a persistent variable"},
            {"变量名", "Variable name"},
            {"增量，可为负", "Delta, may be negative"},
            {"把持久变量的当前值写进日志", "Log the current value of a persistent variable"},
            {"设置玩家级持久变量（按 UUID 存）", "Set a per-player persistent variable (by UUID)"},
            {"给玩家级持久变量加一个增量", "Add a delta to a per-player persistent variable"},
            {"把玩家级变量写进日志（调试用）", "Log a per-player variable (debug)"},
            {"取消事件（仅可取消的事件）", "Cancel the event (cancellable events only)"},

            // ---- 值类型标签 ----
            {"字符串", "string"},
            {"字符串或字符串列表", "string or string list"},
            {"整数", "integer"},
            {"小数", "decimal"},
            {"枚举", "enum"},
            {"配方映射", "recipe map"},
            {"数据包路径映射", "datapack path map"},
            {"进度/成就映射", "advancement map"},
            {"物品映射", "item map"},
            {"方块映射", "block map"},
            {"事件绑定", "event binding"},
            {"配方过滤列表", "recipe filter list"},
            {"配方补丁列表", "recipe patch list"},
            {"标签定义", "tag definition"},
            {"拓扑例外配置", "topology exceptions"},
            {"战利品表映射", "loot table map"},
            {"世界生成映射", "worldgen map"},
            {"断言列表", "assertion list"},
            {"生成器列表", "generator list"},
            {"任意值", "any value"},
            {"数字", "number"},
            {"布尔值", "boolean"},
            {"字符串", "string"},
            {"列表", "list"},
            {"映射", "map"},
            {"任意", "any"},
    };

    private Docs() {
    }

    private static Lang detect() {
        String forced = System.getProperty("uniyaml.lang",
                System.getProperty("uniyaml.lsp.lang", "")).trim().toLowerCase(Locale.ROOT);
        if (forced.startsWith("en")) {
            return Lang.EN;
        }
        if (forced.startsWith("zh")) {
            return Lang.ZH;
        }
        return "zh".equalsIgnoreCase(Locale.getDefault().getLanguage()) ? Lang.ZH : Lang.EN;
    }

    public static Lang lang() {
        return LANG;
    }

    public static boolean english() {
        return LANG == Lang.EN;
    }

    /** 语言相关的格式串（printf 用）：英文环境取 {@code en}。 */
    public static String fmt(String zh, String en) {
        return LANG == Lang.EN ? en : zh;
    }
    /** 中文原样返回（中文环境），否则查表；查不到的保留中文。 */
    public static String tr(String zh) {
        if (zh == null || zh.isEmpty() || LANG == Lang.ZH) {
            return zh;
        }
        for (String[] pair : PAIRS) {
            if (pair[0].equals(zh)) {
                return pair[1];
            }
        }
        return zh;
    }
}
