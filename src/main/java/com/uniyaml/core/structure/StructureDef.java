package com.uniyaml.core.structure;

import com.uniyaml.core.SourceSpan;

/**
 * A compiled multiblock pattern.
 *
 * <p>Coordinates are 0-based inside the box: {@code x} grows to the right, {@code y} grows up
 * (layer 0 is the bottom layer, matching how layers are written in YAML) and {@code z} grows
 * away from the reader. {@code anchor} is the position of the controller block inside the box.
 */
public record StructureDef(String id, String controller,
                           int sizeX, int sizeY, int sizeZ,
                           CellSpec[][][] cells,
                           int anchorX, int anchorY, int anchorZ,
                           boolean mirror, boolean rotate,
                           SourceSpan span) {

    public CellSpec cell(int x, int y, int z) {
        return cells[y][z][x];
    }

    public boolean inside(int x, int y, int z) {
        return x >= 0 && x < sizeX && y >= 0 && y < sizeY && z >= 0 && z < sizeZ;
    }

    /** The controller cell the pattern declares at the anchor. */
    public CellSpec anchorCell() {
        return cell(anchorX, anchorY, anchorZ);
    }

    public int volume() {
        return sizeX * sizeY * sizeZ;
    }

    /** {@code "3x2x3"} - used in messages and by the commands. */
    public String sizeText() {
        return sizeX + "x" + sizeY + "x" + sizeZ;
    }
}
