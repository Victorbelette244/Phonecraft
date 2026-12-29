package com.phonecraft.versus;

import java.util.ArrayList;
import java.util.List;

/** Gem Drop: a gem falls down a shaft onto the ones below it, and four in a row win. A move is the shaft. */
public final class GemDropBoard extends Board {
    public static final int WIDTH = 7;
    public static final int HEIGHT = 6;
    private static final int GEM = 1;
    private static final int LINE = 4;
    private static final int[][] DIRECTIONS = {{1, 0}, {0, 1}, {1, 1}, {1, -1}};

    private final int lastSquare;

    private GemDropBoard(byte[] cells, int turn, int lastSquare) {
        super(cells, turn);
        this.lastSquare = lastSquare;
    }

    static GemDropBoard start() {
        return new GemDropBoard(new byte[WIDTH * HEIGHT], 0, -1);
    }

    @Override
    public int width() {
        return WIDTH;
    }

    @Override
    public int height() {
        return HEIGHT;
    }

    @Override
    public List<Integer> moves() {
        List<Integer> moves = new ArrayList<>();
        for (int x = 0; x < WIDTH && line().isEmpty(); x++) {
            if (cells[x] == EMPTY) {
                moves.add(x);
            }
        }
        return moves;
    }

    @Override
    public int target(int move) {
        int y = HEIGHT - 1;
        while (y > 0 && cells[y * WIDTH + move] != EMPTY) {
            y--;
        }
        return y * WIDTH + move;
    }

    @Override
    public int origin(int move) {
        return -1;
    }

    @Override
    public Board after(int move) {
        byte[] next = copy();
        int square = target(move);
        next[square] = (byte) (GEM + turn * SECOND);
        return new GemDropBoard(next, 1 - turn, square);
    }

    /** The squares of the row that won, or none. Only the last gem can have completed one. */
    public List<Integer> line() {
        if (lastSquare < 0) {
            return List.of();
        }
        for (int[] direction : DIRECTIONS) {
            List<Integer> line = new ArrayList<>(List.of(lastSquare));
            for (int sign = -1; sign <= 1; sign += 2) {
                int x = lastSquare % WIDTH + sign * direction[0];
                int y = lastSquare / WIDTH + sign * direction[1];
                while (isInside(x, y) && cells[y * WIDTH + x] == cells[lastSquare]) {
                    line.add(y * WIDTH + x);
                    x += sign * direction[0];
                    y += sign * direction[1];
                }
            }
            if (line.size() >= LINE) {
                return line;
            }
        }
        return List.of();
    }

    @Override
    public Outcome outcome() {
        if (!line().isEmpty()) {
            return new Outcome(Ending.LINE, 1 - turn);
        }
        return moves().isEmpty() ? new Outcome(Ending.FULL, -1) : Outcome.NONE;
    }
}
