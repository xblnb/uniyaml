package com.uniyaml.script;

import net.minecraft.server.MinecraftServer;

/** Context passed to script directives. */
public record ScriptContext(MinecraftServer server) {
}
