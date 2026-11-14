package com.uniyaml.script;

import net.minecraft.server.MinecraftServer;

/**
 * 脚本执行期可用的上下文。
 *
 * @param server 当前服务端实例（纯客户端环境下可能为 {@code null}）
 */
public record ScriptContext(MinecraftServer server) {
}
