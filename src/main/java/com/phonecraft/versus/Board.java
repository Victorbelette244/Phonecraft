package com.phonecraft.versus;

import java.util.Arrays;
import java.util.List;

/**
 * A position in a game for two, which never changes: a move gives a new one. The sides are 0, which begins, and 1.
 * Squares count from the top left as side 0 sees the board, and a piece of side 1 has {@link #SECOND} added.
 */
public abstract class Board {
    public static final int EMPTY = 0;
    public static final int SECOND = 8;

    /** How a game stands. The winner is -1 for a draw, and while the game goes on. */
    public record Outcome(Ending ending, int winner) {
        public static final Outcome NONE = new Outcome(Ending.NONE, -1);
    }

    protected final byte[] cells;
    protected final int turn;

    protected Board(byte[] cells, int turn) {
        this.cells = cells;
        this.turn = turn;
    }

    public abstract int width();

    public abstract int height();

    /** Every move that the side to move may make. */
    public abstract List<Integer> moves();

    /** The position after one of {@link #moves()}. */
    public abstract Board after(int move);

    public abstract Outcome outcome();

    /** The square on which a piece lands. */
    public abstract int target(int move);

    /** The square from which a piece moves, or -1 for one that comes from outside. */
    public abstract int origin(int move);

    public final int turn() {
        return turn;
    }

    public final int at(int square) {
        return cells[square];
    }

    public static int side(int piece) {
        return piece >= SECOND ? 1 : 0;
    }

    public static int kind(int piece) {
        return piece & SECOND - 1;
    }

    protected final boolean isOwn(int square) {
        return cells[square] != EMPTY && side(cells[square]) == turn;
    }

    protected final boolean isOther(int square) {
        return cells[square] != EMPTY && side(cells[square]) != turn;
    }

    protected final boolean isInside(int x, int y) {
        return x >= 0 && y >= 0 && x < width() && y < height();
    }

    protected final byte[] copy() {
        return Arrays.copyOf(cells, cells.length);
    }
}
