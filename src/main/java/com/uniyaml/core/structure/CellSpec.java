package com.uniyaml.core.structure;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * What one cell of a multiblock pattern accepts.
 *
 * <p>The runtime hands every cell a {@link BlockView}; the matcher asks this record whether
 * that block fits. All four kinds are pure data, so the same code decides in the editor, in
 * the offline self-check and in the running game.
 */
public record CellSpec(Kind kind, String id, Map<String, String> states) {

    public enum Kind {
        /** exactly this block id (with an optional state subset) */
        BLOCK,
        /** any block that carries this tag, e.g. {@code #c:glass_blocks} */
        TAG,
        /** must be air (an empty slot the machine needs) */
        AIR,
        /** any non-air block: a filler position the shape does not care about */
        ANY
    }

    public static CellSpec block(String id, Map<String, String> states) {
        return new CellSpec(Kind.BLOCK, id, Map.copyOf(states));
    }

    public static CellSpec tag(String tag, Map<String, String> states) {
        return new CellSpec(Kind.TAG, tag, Map.copyOf(states));
    }

    public static final CellSpec AIR = new CellSpec(Kind.AIR, null, Map.of());
    public static final CellSpec ANY = new CellSpec(Kind.ANY, null, Map.of());

    /**
     * @param worldTags the tags the tested block belongs to; only consulted for {@link Kind#TAG}
     */
    public boolean matches(BlockView block, java.util.Set<String> worldTags) {
        return switch (kind) {
            case AIR -> block.air();
            case ANY -> !block.air();
            case BLOCK -> !block.air() && id.equals(block.id()) && hasStates(block);
            case TAG -> !block.air() && worldTags.contains(id) && hasStates(block);
        };
    }

    /** Every state written in the pattern must be present with that exact value. */
    private boolean hasStates(BlockView block) {
        if (states.isEmpty()) {
            return true;
        }
        for (Map.Entry<String, String> entry : states.entrySet()) {
            String actual = block.states().get(entry.getKey());
            if (actual == null || !actual.equalsIgnoreCase(entry.getValue())) {
                return false;
            }
        }
        return true;
    }

    /** A compact, human-and-machine readable form used by the mismatch report. */
    public String describe() {
        return switch (kind) {
            case AIR -> "air";
            case ANY -> "any block";
            case BLOCK -> id + suffix();
            case TAG -> "#" + stripHash(id) + suffix();
        };
    }

    private String suffix() {
        if (states.isEmpty()) {
            return "";
        }
        Map<String, String> sorted = new LinkedHashMap<>();
        states.keySet().stream().sorted().forEach(key -> sorted.put(key, states.get(key)));
        StringBuilder text = new StringBuilder("[");
        boolean first = true;
        for (Map.Entry<String, String> entry : sorted.entrySet()) {
            if (!first) {
                text.append(',');
            }
            first = false;
            text.append(entry.getKey()).append('=').append(entry.getValue().toLowerCase(Locale.ROOT));
        }
        return text.append(']').toString();
    }

    public static String stripHash(String tag) {
        return tag.startsWith("#") ? tag.substring(1) : tag;
    }

    public static CellSpec air() {
        return AIR;
    }

    public static CellSpec any() {
        return ANY;
    }
}
