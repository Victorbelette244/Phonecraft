package com.phonecraft.tv;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Divides connected screen blocks, seen as cells of a flat grid, into televisions. Those are always rectangles. */
public final class ScreenLayout {
    public static final int MAX_COLUMNS = 32;
    public static final int MAX_ROWS = 18;

    /** The column counts to the right and the row counts up. */
    public record Cell(int column, int row) {}

    /** A television, with its bottom left cell. The number is that of the one it grew or shrank from, or empty. */
    public record Tv(int column, int row, int columns, int rows, String number) {}

    private ScreenLayout() {}

    /**
     * Takes the largest rectangle, then the largest of what is left, and so on. The cells come with the number of the
     * television they were part of, or an empty text. Each number is given out once.
     */
    public static List<Tv> divide(Map<Cell, String> cells) {
        Set<Cell> left = new HashSet<>(cells.keySet());
        Set<String> used = new HashSet<>();
        List<Tv> found = new ArrayList<>();
        while (!left.isEmpty()) {
            Map<Cell, Integer> runs = runs(left);
            int largest = 0;
            List<Tv> candidates = new ArrayList<>();
            for (Cell cell : left) {
                int columns = MAX_COLUMNS;
                for (int rows = 1; rows <= MAX_ROWS; rows++) {
                    columns = Math.min(columns, runs.getOrDefault(new Cell(cell.column, cell.row + rows - 1), 0));
                    if (columns == 0) {
                        break;
                    }
                    if (columns * rows > largest) {
                        largest = columns * rows;
                        candidates.clear();
                    }
                    if (columns * rows == largest) {
                        candidates.add(new Tv(cell.column, cell.row, columns, rows, ""));
                    }
                }
            }
            Tv best = null;
            int bestKept = 0;
            for (Tv tv : candidates) {
                Map.Entry<String, Integer> main = mainNumber(cells, used, new Cell(tv.column, tv.row), tv.columns, tv.rows);
                // Among equals, the one that keeps most of an old television wins, and then the lowest on the left.
                if (best == null || main.getValue() > bestKept || main.getValue() == bestKept
                        && (tv.row < best.row || tv.row == best.row && tv.column < best.column)) {
                    best = new Tv(tv.column, tv.row, tv.columns, tv.rows, main.getKey());
                    bestKept = main.getValue();
                }
            }
            for (int row = 0; row < best.rows; row++) {
                for (int column = 0; column < best.columns; column++) {
                    left.remove(new Cell(best.column + column, best.row + row));
                }
            }
            used.add(best.number);
            found.add(best);
        }
        return found;
    }

    /** For each cell, how many there are from it to the right without a gap, up to the widest television. */
    private static Map<Cell, Integer> runs(Set<Cell> cells) {
        Map<Cell, Integer> runs = new HashMap<>();
        for (Cell cell : cells) {
            int length = 1;
            while (length < MAX_COLUMNS && cells.contains(new Cell(cell.column + length, cell.row))) {
                length++;
            }
            runs.put(cell, length);
        }
        return runs;
    }

    /** The number that most cells of a rectangle have, and how many that are. */
    private static Map.Entry<String, Integer> mainNumber(Map<Cell, String> cells, Set<String> used, Cell corner, int columns, int rows) {
        Map<String, Integer> counts = new HashMap<>();
        for (int row = 0; row < rows; row++) {
            for (int column = 0; column < columns; column++) {
                String number = cells.get(new Cell(corner.column + column, corner.row + row));
                if (!number.isEmpty() && !used.contains(number)) {
                    counts.merge(number, 1, Integer::sum);
                }
            }
        }
        return counts.entrySet().stream().max(Map.Entry.comparingByValue()).orElse(Map.entry("", 0));
    }
}
