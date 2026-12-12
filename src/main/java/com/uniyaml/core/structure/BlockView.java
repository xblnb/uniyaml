package com.uniyaml.core.structure;

import java.util.Map;

/**
 * The only thing the matcher needs to know about the world: what block sits at a position.
 *
 * <p>Keeping this an interface is what lets the same matcher run against a real
 * {@code ServerLevel}, against the offline self-check and against a structure file.
 */
public interface BlockView {

    /** Namespaced block id, e.g. {@code minecraft:furnace}. */
    String id();

    /** Block state properties; an empty map means "no properties known". */
    Map<String, String> states();

    /** True when the position holds no block. */
    boolean air();

    /** A block with an id and states that is not air. */
    static BlockView of(String id, Map<String, String> states) {
        return new SimpleBlockView(id, Map.copyOf(states), false);
    }

    static BlockView of(String id) {
        return new SimpleBlockView(id, Map.of(), false);
    }

    BlockView AIR = new SimpleBlockView("minecraft:air", Map.of(), true);

    /** Plain value object; used by the tests and by the non-world sources. */
    record SimpleBlockView(String id, Map<String, String> states, boolean air) implements BlockView {
    }
}
