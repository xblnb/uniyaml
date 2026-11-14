package com.uniyaml.runtime;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import com.mojang.logging.LogUtils;
import com.uniyaml.core.vars.Variables;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;

/**
 * 持久变量的落盘：世界存档目录下的 {@code uniyaml-vars.json}。
 *
 * <p>写盘是"脏标记 + tick 检查"：动作里只置位，真正读写在 tick 里做，
 * 避免每条事件都碰磁盘。服务端停止时强制落盘一次。</p>
 */
public final class VariableStore {

    private static final Logger LOGGER = LogUtils.getLogger();

    private static Path file;
    private static boolean dirty;

    private VariableStore() {
    }

    public static void load(MinecraftServer server) {
        file = server.getWorldPath(LevelResource.ROOT).resolve("uniyaml-vars.json");
        Variables.INSTANCE.clear();
        try {
            if (Files.isRegularFile(file)) {
                Variables.fromJson(Files.readString(file, StandardCharsets.UTF_8))
                        .snapshot().forEach(Variables.INSTANCE::set);
                LOGGER.info("UniYAML: 已载入 {} 个持久变量", Variables.INSTANCE.size());
            }
        } catch (Exception e) {
            LOGGER.error("UniYAML: 读取持久变量失败 {}", file, e);
        }
        dirty = false;
    }

    public static void markDirty() {
        dirty = true;
    }

    /** tick 里调用：有变化才写。 */
    public static void flushIfDirty() {
        if (!dirty || file == null) {
            return;
        }
        save();
    }

    public static void save() {
        if (file == null) {
            return;
        }
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, Variables.INSTANCE.toJson(), StandardCharsets.UTF_8);
            dirty = false;
        } catch (Exception e) {
            LOGGER.error("UniYAML: 写入持久变量失败 {}", file, e);
        }
    }

    public static Path file() {
        return file;
    }
}
