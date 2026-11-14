package com.uniyaml.platform;

/**
 * 当前加载器实现的持有者。
 *
 * <p>入口点（各加载器自己的类）在构造时调用 {@link #set}，之后共享代码只认这个接口。</p>
 */
public final class Platforms {

    private static volatile Platform platform;

    private Platforms() {
    }

    public static void set(Platform instance) {
        if (platform != null) {
            throw new IllegalStateException("Platform 已经设置过，不能重复初始化");
        }
        platform = instance;
    }

    public static Platform get() {
        Platform instance = platform;
        if (instance == null) {
            throw new IllegalStateException("Platform 尚未初始化：加载器入口必须先调用 Platforms.set(...)");
        }
        return instance;
    }

    public static boolean isSet() {
        return platform != null;
    }
}
