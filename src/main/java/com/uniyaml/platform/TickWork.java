package com.uniyaml.platform;

import com.uniyaml.core.Perf;

import net.minecraft.server.MinecraftServer;

/**
 * The work we do every server tick. It is meant to be constant time (a counter check and a
 * dirty check), and this is where it is measured so {@code /uniyaml perf} can prove it.
 */
public final class TickWork {

    private TickWork() {
    }

    public static void run(MinecraftServer server) {
        long start = System.nanoTime();
        try {
            RecipeDump.tick(server);                                // first snapshot before removals
            com.uniyaml.script.RecipeRemover.onServerTick(server);  // only acts when the count changes
            com.uniyaml.runtime.VariableStore.flushIfDirty();       // only writes when dirty
        } finally {
            Perf.record("tick", System.nanoTime() - start);
        }
    }
}
