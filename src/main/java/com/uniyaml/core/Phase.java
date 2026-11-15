package com.uniyaml.core;

import java.util.List;

/**
 * 指令的生效阶段。决定"改了要不要重启"。
 *
 * <p>KubeJS 用三个文件夹表达阶段；我们<b>由指令本身决定阶段</b>，文件夹只做人类可读的分组。
 * 这样不会出现"把配方写进 startup/ 然后疑惑为什么热重载没生效"。</p>
 */
public enum Phase {

    /** 注册期：需要重启游戏（items / blocks / worldgen）。 */
    STARTUP,
    /** 数据期：跟随资源重载（配方、标签、补丁、断言）。 */
    DATA,
    /** 运行期：热重载即可生效，但只产生游戏内副作用（事件、日志）。 */
    RUNTIME;

    /**
     * 启动期指令：注册要在模组构造期完成（items/blocks）；
     * worldgen 更严格——世界生成注册表在服务器对象构造之前就加载完了，改完必须重启。
     */
    public static final List<String> STARTUP_DIRECTIVES = List.of("items", "blocks", "worldgen");
    public static final List<String> DATA_DIRECTIVES = List.of("recipes", "recipe_remove",
            "recipes_patch", "tags", "datapack", "generate", "assert", "topology", "loot");

    public static Phase of(String directive) {
        if (STARTUP_DIRECTIVES.contains(directive)) {
            return STARTUP;
        }
        if (DATA_DIRECTIVES.contains(directive)) {
            return DATA;
        }
        return RUNTIME;
    }

    public String label() {
        return switch (this) {
            case STARTUP -> "启动期（需重启）";
            case DATA -> "数据期（可热重载）";
            case RUNTIME -> "运行期（热重载）";
        };
    }

    /** 推荐目录名，用于诊断提示。 */
    public String folder() {
        return switch (this) {
            case STARTUP -> "startup";
            case DATA -> "server";
            case RUNTIME -> "server";
        };
    }
}
