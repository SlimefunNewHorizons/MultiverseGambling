package com.chagui68.multiversegambling.world.board;

/**
 * Geometry of a rectangular board of blocks laid out on an arena floor.
 *
 * <p>Coordinates are relative to the middle of the arena: column {@code 0} sits at
 * {@link #originX()} along X and row {@code 0} at {@link #originZ()} along Z, so the
 * board never has to know where on the world grid its arena happens to be. The class
 * is deliberately free of Bukkit, which is what makes it unit tested.</p>
 */
public record BoardGrid(int columns, int rows, int originX, int originZ) {

    public BoardGrid {
        if (columns < 1 || rows < 1) {
            throw new IllegalArgumentException("a board needs at least one cell, got "
                    + columns + "x" + rows);
        }
    }

    /**
     * A grid of that size centred on the arena, so an odd number of columns leaves a
     * cell right in the middle and an even one starts one block to the west.
     */
    public static BoardGrid centered(int columns, int rows) {
        return new BoardGrid(columns, rows, -((columns - 1) / 2), -((rows - 1) / 2));
    }

    /**
     * How many cells the board holds.
     */
    public int cellCount() {
        return columns * rows;
    }

    /**
     * Offset of a cell along X, in blocks from the middle of the arena.
     */
    public int dx(int cell) {
        return originX + cell % columns;
    }

    /**
     * Offset of a cell along Z, in blocks from the middle of the arena.
     */
    public int dz(int cell) {
        return originZ + cell / columns;
    }

    /**
     * True when the board, its one block frame included, fits inside an arena of that
     * radius without touching the platform border, the fence or the lamps.
     */
    public boolean fitsIn(int radius) {
        return originX - 1 >= -radius + 1 && originX + columns <= radius - 1
                && originZ - 1 >= -radius + 1 && originZ + rows <= radius - 1;
    }

    /**
     * The one block frame round the board, as {@code {dx, dz}} offsets in order round it:
     * along the north edge, down the east side, back along the south edge and up the west
     * side. Lights chasing round a casino sign follow this order.
     */
    public int[][] ring() {
        int west = originX - 1;
        int east = originX + columns;
        int north = originZ - 1;
        int south = originZ + rows;
        int[][] out = new int[2 * (columns + 2) + 2 * rows][];
        int i = 0;
        for (int x = west; x <= east; x++) {
            out[i++] = new int[]{x, north};
        }
        for (int z = north + 1; z < south; z++) {
            out[i++] = new int[]{east, z};
        }
        for (int x = east; x >= west; x--) {
            out[i++] = new int[]{x, south};
        }
        for (int z = south - 1; z > north; z--) {
            out[i++] = new int[]{west, z};
        }
        return out;
    }

    /**
     * Cells that touch a cell, diagonals included, for the shock wave of a blast.
     */
    public java.util.List<Integer> around(int cell) {
        java.util.List<Integer> out = new java.util.ArrayList<>();
        int column = cell % columns;
        int row = cell / columns;
        for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                int c = column + dx;
                int r = row + dz;
                if ((dx != 0 || dz != 0) && c >= 0 && c < columns && r >= 0 && r < rows) {
                    out.add(r * columns + c);
                }
            }
        }
        return out;
    }

    /**
     * Cell at those offsets, or {@code -1} when they fall outside the board.
     */
    public int indexAt(int dx, int dz) {
        int column = dx - originX;
        int row = dz - originZ;
        if (column < 0 || column >= columns || row < 0 || row >= rows) {
            return -1;
        }
        return row * columns + column;
    }
}
