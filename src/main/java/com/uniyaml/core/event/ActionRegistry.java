package com.uniyaml.core.event;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.uniyaml.core.FieldSpec;
import com.uniyaml.core.ValueKind;

/** All event actions. */
public final class ActionRegistry {

    private static final Map<String, ActionSpec> ACTIONS = new LinkedHashMap<>();

    static {
        register(ActionSpec.of("message", "给玩家发一条聊天消息",
                FieldSpec.required("text", ValueKind.STRING, "消息文本，支持 & 颜色码")));

        register(ActionSpec.of("give", "给玩家物品",
                FieldSpec.required("item", ValueKind.STRING, "物品 id"),
                FieldSpec.optional("count", ValueKind.INT, "数量，默认 1")));

        register(ActionSpec.of("heal", "治疗玩家",
                FieldSpec.required("amount", ValueKind.FLOAT, "治疗量（点）")));

        register(ActionSpec.of("damage", "对玩家造成伤害",
                FieldSpec.required("amount", ValueKind.FLOAT, "伤害量（点）")));

        register(ActionSpec.of("run_command", "以玩家身份执行命令",
                FieldSpec.required("command", ValueKind.STRING, "不带前导 / 的命令"),
                FieldSpec.optional("store", ValueKind.STRING,
                        "把命令的整数结果写进变量（写 name 或 pvar.name），条件里用 vars.name 读")));

        register(ActionSpec.of("run_function", "调用一个数据包函数（自己的或任何数据包的）",
                FieldSpec.required("id", ValueKind.STRING, "函数 id，例如 uniyaml:start_ritual"),
                FieldSpec.optional("store", ValueKind.STRING,
                        "把函数的整数结果写进变量（写 name 或 pvar.name）")));

        register(ActionSpec.of("sound", "播放音效",
                FieldSpec.required("id", ValueKind.STRING, "音效 id"),
                FieldSpec.optional("volume", ValueKind.FLOAT, "音量，默认 1"),
                FieldSpec.optional("pitch", ValueKind.FLOAT, "音调，默认 1")));

        register(ActionSpec.of("title", "显示标题",
                FieldSpec.required("text", ValueKind.STRING, "主标题"),
                FieldSpec.optional("subtitle", ValueKind.STRING, "副标题")));

        register(ActionSpec.of("log", "写一条日志（调试事件是否触发）",
                FieldSpec.required("text", ValueKind.STRING, "日志文本")));

        register(ActionSpec.of("effect", "给玩家一个状态效果",
                FieldSpec.required("id", ValueKind.STRING, "效果 id，例如 minecraft:speed"),
                FieldSpec.required("seconds", ValueKind.FLOAT, "持续秒数"),
                FieldSpec.optional("amplifier", ValueKind.INT, "等级，默认 0（I 级）")));

        register(ActionSpec.of("xp", "给玩家经验",
                FieldSpec.required("amount", ValueKind.INT, "经验点数")));

        register(ActionSpec.of("set_block", "在指定坐标放置方块",
                FieldSpec.required("x", ValueKind.INT, "坐标 X"),
                FieldSpec.required("y", ValueKind.INT, "坐标 Y"),
                FieldSpec.required("z", ValueKind.INT, "坐标 Z"),
                FieldSpec.required("block", ValueKind.STRING, "方块 id")));

        register(ActionSpec.of("teleport", "把玩家传送到坐标",
                FieldSpec.required("x", ValueKind.FLOAT, "坐标 X"),
                FieldSpec.required("y", ValueKind.FLOAT, "坐标 Y"),
                FieldSpec.required("z", ValueKind.FLOAT, "坐标 Z")));

        register(ActionSpec.of("set_var", "设置持久变量（写入世界存档）",
                FieldSpec.required("name", ValueKind.STRING, "变量名，例如 heals"),
                FieldSpec.required("value", ValueKind.FLOAT, "数值")));

        register(ActionSpec.of("add_var", "给持久变量加一个增量",
                FieldSpec.required("name", ValueKind.STRING, "变量名"),
                FieldSpec.required("delta", ValueKind.FLOAT, "增量，可为负")));

        register(ActionSpec.of("log_var", "把持久变量的当前值写进日志",
                FieldSpec.required("name", ValueKind.STRING, "变量名")));

        register(ActionSpec.of("set_pvar", "设置玩家级持久变量（按 UUID 存）",
                FieldSpec.required("name", ValueKind.STRING, "变量名"),
                FieldSpec.required("value", ValueKind.FLOAT, "数值")));

        register(ActionSpec.of("add_pvar", "给玩家级持久变量加一个增量",
                FieldSpec.required("name", ValueKind.STRING, "变量名"),
                FieldSpec.required("delta", ValueKind.FLOAT, "增量，可为负")));

        register(ActionSpec.of("log_pvar", "把玩家级变量写进日志（调试用）",
                FieldSpec.required("name", ValueKind.STRING, "变量名")));

        register(ActionSpec.of("cancel", "取消事件（仅可取消的事件）"));
    }

    private ActionRegistry() {
    }

    private static void register(ActionSpec spec) {
        ACTIONS.put(spec.id(), spec);
    }

    public static Optional<ActionSpec> get(String id) {
        return Optional.ofNullable(ACTIONS.get(id));
    }

    public static Set<String> ids() {
        return ACTIONS.keySet();
    }

    public static List<ActionSpec> all() {
        return List.copyOf(ACTIONS.values());
    }
}
