package com.uniyaml.platform;

/** Current platform. */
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
