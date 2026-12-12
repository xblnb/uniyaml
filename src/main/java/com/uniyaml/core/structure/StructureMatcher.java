package com.uniyaml.core.structure;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Decides whether a multiblock pattern is present in the world.
 *
 * <p>The controller block is the origin: every cell is placed at
 * {@code controller + rotateMirror(cell - anchor)}. Rotation happens around the anchor, so the
 * controller never moves, which is what players expect from a machine whose core block stays
 * in place while the shell is rotated with a wrench.
 *
 * <p>Only a view of the world is needed ({@link World}), so the offline self-check and the game
 * run the exact same matching code.
 */
public final class StructureMatcher {

    /** Any position inside a level. */
    public record Pos(int x, int y, int z) {
    }

    /** The block at a position plus the tags it belongs to. */
    public interface World {
        BlockView block(int x, int y, int z);

        /** Tags of the block at the position; may return an empty set when unknown. */
        default Set<String> tags(int x, int y, int z) {
            return Set.of();
        }
    }

    /** One cell that did not fit, already translated to world coordinates. */
    public record Mismatch(int x, int y, int z, CellSpec expected, BlockView actual) {
    }

    /** The verdict for one placement. */
    public record Result(boolean matched, int rotation, boolean mirrored, List<Mismatch> mismatches) {

        public static Result noMatch(List<Mismatch> mismatches) {
            return new Result(false, 0, false, List.copyOf(mismatches));
        }

        /** At most {@code limit} mismatches, for messages that should stay readable. */
        public List<Mismatch> first(int limit) {
            return mismatches.size() <= limit ? mismatches : mismatches.subList(0, limit);
        }
    }

    private StructureMatcher() {
    }

    /**
     * Try every rotation and mirror the definition allows and return the first placement that
     * fits. When nothing fits, the result carries the mismatches of the closest attempt, so the
     * player learns what is actually wrong instead of just "no".
     */
    public static Result match(StructureDef def, Pos controller, World world) {
        List<Mismatch> closest = null;
        int rotations = def.rotate() ? 4 : 1;
        boolean[] mirrors = def.mirror() ? new boolean[]{false, true} : new boolean[]{false};
        for (boolean mirrored : mirrors) {
            for (int rotation = 0; rotation < rotations; rotation++) {
                List<Mismatch> mismatches = new ArrayList<>();
                for (int y = 0; y < def.sizeY(); y++) {
                    for (int z = 0; z < def.sizeZ(); z++) {
                        for (int x = 0; x < def.sizeX(); x++) {
                            CellSpec expected = def.cell(x, y, z);
                            Pos target = place(def, controller, rotation, mirrored, x, y, z);
                            BlockView actual = world.block(target.x(), target.y(), target.z());
                            if (actual == null) {
                                actual = BlockView.AIR;
                            }
                            if (!expected.matches(actual, world.tags(target.x(), target.y(), target.z()))) {
                                mismatches.add(new Mismatch(target.x(), target.y(), target.z(),
                                        expected, actual));
                            }
                        }
                    }
                }
                if (mismatches.isEmpty()) {
                    return new Result(true, rotation, mirrored, List.of());
                }
                if (closest == null || mismatches.size() < closest.size()) {
                    closest = mismatches;
                }
            }
        }
        return Result.noMatch(closest == null ? List.of() : closest);
    }

    /** World position of pattern cell ({@code x,y,z}) for the given rotation and mirror. */
    public static Pos place(StructureDef def, Pos controller, int rotation, boolean mirrored,
                            int x, int y, int z) {
        int dx = x - def.anchorX();
        int dz = z - def.anchorZ();
        if (mirrored) {
            dx = -dx;
        }
        int turnedX = dx;
        int turnedZ = dz;
        switch (((rotation % 4) + 4) % 4) {
            case 1 -> {
                turnedX = -dz;
                turnedZ = dx;
            }
            case 2 -> {
                turnedX = -dx;
                turnedZ = -dz;
            }
            case 3 -> {
                turnedX = dz;
                turnedZ = -dx;
            }
            default -> {
            }
        }
        return new Pos(controller.x() + turnedX, controller.y() + y - def.anchorY(),
                controller.z() + turnedZ);
    }

    /** The rotation/mirror that the pattern would need to exist as placed, if any. */
    public static String describePlacement(Result result) {
        if (!result.matched()) {
            return "none";
        }
        String mirror = result.mirrored() ? "mirrored " : "";
        return mirror + (result.rotation() * 90) + "deg";
    }

    /** A world backed by an explicit map, used by the offline self-check. */
    public static final class FixedWorld implements World {
        private final Map<String, BlockView> blocks;
        private final Map<String, Set<String>> tags;

        public FixedWorld(Map<String, BlockView> blocks) {
            this(blocks, Map.of());
        }

        public FixedWorld(Map<String, BlockView> blocks, Map<String, Set<String>> tags) {
            this.blocks = blocks;
            this.tags = tags;
        }

        @Override
        public BlockView block(int x, int y, int z) {
            return blocks.getOrDefault(key(x, y, z), BlockView.AIR);
        }

        @Override
        public Set<String> tags(int x, int y, int z) {
            return tags.getOrDefault(key(x, y, z), Set.of());
        }

        public FixedWorld put(int x, int y, int z, BlockView block) {
            blocks.put(key(x, y, z), block);
            return this;
        }

        public static String key(int x, int y, int z) {
            return x + "," + y + "," + z;
        }
    }
}
