package com.uniyaml.core.function;

import java.util.ArrayList;
import java.util.List;

import com.uniyaml.core.Docs;

/**
 * The shape generators: pure functions that return the {@code layers} of a multiblock.
 *
 * <p>Each one is total and bounded ({@link #MAX_CELLS}), so the compiler can always say how big
 * the pattern is - that is what lets the editor preview it and what keeps a script from expanding
 * into something nobody can reason about.
 *
 * <p>Geometry convention matches {@code structures:}: a layer is a list of z rows, each row is a
 * string of x characters, the first layer is the bottom one.
 */
public final class ShapeFunctions {

    /** Hard ceiling for one generated pattern; 32x32x32. */
    public static final int MAX_CELLS = 32 * 32 * 32;

    private ShapeFunctions() {
    }

    /**
     * One square ring layer. {@code center} fills the hole (empty by default), which is how a
     * ritual puts its altar at the middle of the circle.
     */
    public static List<String> ring(int radius, String symbol, int thickness, String center) {
        char cell = symbol(symbol);
        char middle = center == null || center.isEmpty() || center.equals(" ") ? ' ' : symbol(center);
        int size = radius * 2 + 1;
        if (thickness < 1 || thickness > radius) {
            throw new IllegalArgumentException(Docs.fmt(
                    "厚度必须在 1..radius 之间，现在 radius=" + radius + " thickness=" + thickness,
                    "thickness must be within 1..radius; radius=" + radius + " thickness=" + thickness));
        }
        guard(size * size);
        List<String> rows = new ArrayList<>(size);
        for (int z = 0; z < size; z++) {
            StringBuilder row = new StringBuilder(size);
            for (int x = 0; x < size; x++) {
                int distance = Math.max(Math.abs(x - radius), Math.abs(z - radius));
                boolean border = distance <= radius && distance > radius - thickness;
                boolean middleCell = x == radius && z == radius;
                row.append(border ? cell : (middleCell ? middle : ' '));
            }
            rows.add(row.toString());
        }
        return List.of(String.join("\n", rows));
    }

    /** One solid layer (depth rows of width characters). */
    public static List<String> plate(int width, int depth, String symbol) {
        char cell = symbol(symbol);
        guard(width * depth);
        List<String> rows = new ArrayList<>(depth);
        String row = String.valueOf(cell).repeat(width);
        for (int z = 0; z < depth; z++) {
            rows.add(row);
        }
        return List.of(String.join("\n", rows));
    }

    public static List<String> box(int width, int height, int depth, String symbol, boolean hollow) {
        char cell = symbol(symbol);
        guard(width * height * depth);
        List<String> layers = new ArrayList<>(height);
        for (int y = 0; y < height; y++) {
            List<String> rows = new ArrayList<>(depth);
            for (int z = 0; z < depth; z++) {
                StringBuilder row = new StringBuilder(width);
                for (int x = 0; x < width; x++) {
                    boolean inside = hollow
                            && x > 0 && x < width - 1
                            && y > 0 && y < height - 1
                            && z > 0 && z < depth - 1;
                    row.append(inside ? ' ' : cell);
                }
                rows.add(row.toString());
            }
            layers.add(String.join("\n", rows));
        }
        return layers;
    }

    public static List<String> repeat(String layer, int times) {
        String[] rows = layer.split("\\r?\\n", -1);
        int cells = 0;
        for (String row : rows) {
            cells += row.length();
        }
        guard(cells * times);
        List<String> layers = new ArrayList<>(times);
        for (int i = 0; i < times; i++) {
            layers.add(layer);
        }
        return layers;
    }

    private static char symbol(String symbol) {
        if (symbol.length() != 1) {
            throw new IllegalArgumentException(Docs.fmt(
                    "符号必须是单个字符，现在是 `" + symbol + "`（长度 " + symbol.length() + "）",
                    "symbol must be one character, got `" + symbol + "` (length " + symbol.length() + ")"));
        }
        char cell = symbol.charAt(0);
        if (cell == '\n' || cell == '\r' || cell == ' ' || cell == '.') {
            throw new IllegalArgumentException(Docs.fmt(
                    "符号不能是空白或 `.`（它们表示空气）",
                    "symbol must not be whitespace or `.` (both mean air)"));
        }
        return cell;
    }

    private static void guard(int cells) {
        if (cells > MAX_CELLS) {
            throw new IllegalArgumentException(Docs.fmt(
                    "生成的图案太大: " + cells + " 格，上限 " + MAX_CELLS + " 格",
                    "the generated pattern is too large: " + cells + " cells, limit " + MAX_CELLS));
        }
    }
}
