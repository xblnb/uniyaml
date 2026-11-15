package com.uniyaml.script;

import com.uniyaml.core.content.ContentBootstrap;

/**
 * 启动期加载的内容快照（物品/方块定义）。
 *
 * <p>注册只能发生在模组构造期，服务端启动时的重载拿不到那份快照，
 * 所以放在这里让两边都能读：平台适配层写入，{@link ScriptManager} 用来判断"要不要重启"。</p>
 */
public final class StartupContent {

    private static ContentBootstrap.Content content =
            new ContentBootstrap.Content(java.util.Map.of(), java.util.Map.of(), java.util.List.of(),
                    java.util.List.of());

    private StartupContent() {
    }

    public static void set(ContentBootstrap.Content loaded) {
        content = loaded;
    }

    public static ContentBootstrap.Content get() {
        return content;
    }
}
