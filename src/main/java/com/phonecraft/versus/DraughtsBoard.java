package com.phonecraft.versus;

import java.util.ArrayList;
import java.util.List;

/**
 * Draughts on 8 by 8 squares. Whoever can jump must, and goes on for as long as the same piece can. Each jump is a move of
 * its own, so the turn can stay with one side. A man that becomes a king stops there. A move is from + to * 64.
 */
public final class DraughtsBoard extends Board {
    public static final int MAN = 1;
    public static final int KING = 2;
    private static final int SIZE = 8;
    /** After this many moves in which no man moved and nothing was taken, it is a draw. */
    private static final int QUIET_MOVES = 80;

    /** The piece that has to jump on, or -1. */
    private final int jumping;
    private final int quietMoves;

    private DraughtsBoard(byte[] cells, int turn, int jumping, int quietMoves) {
        super(cells, turn);
        this.jumping = jumping;
        this.quietMoves = quietMoves;
    }

    static DraughtsBoard start() {
        byte[] cells = new byte[SIZE * SIZE];
        for (int square = 0; square < cells.length; square++) {
            int y = square / SIZE;
            if ((square % SIZE + y) % 2 == 1 && (y < 3 || y > 4)) {
                cells[square] = (byte) (y < 3 ? MAN + SECOND : MAN);
            }
        }
        return new DraughtsBoard(cells, 0, -1, 0);
    }

    /** For tests: pieces as letters, of which capitals are kings, and x and o are side 0 and 1. */
    public static DraughtsBoard of(String picture, int turn) {
        byte[] cells = new byte[SIZE * SIZE];
        for (int square = 0; square < cells.length; square++) {
            cells[square] = switch (picture.charAt(square)) {
                case 'x' -> MAN;
                case 'X' -> KING;
                case 'o' -> MAN + SECOND;
                case 'O' -> KING + SECOND;
                default -> EMPTY;
            };
        }
        return new DraughtsBoard(cells, turn, -1, 0);
    }

    @Override
    public int width() {
        return SIZE;
    }

    @Override
    public int height() {
        return SIZE;
    }

    @Override
    public int origin(int move) {
        return move % 64;
    }

    @Override
    public int target(int move) {
        return move / 64;
    }

    private static boolean isJump(int move) {
        return Math.abs(move % 64 / SIZE - move / 64 / SIZE) == 2;
    }

    /** Whether the side to move has to take something. */
    public boolean mustJump() {
        List<Integer> moves = moves();
        return !moves.isEmpty() && isJump(moves.getFirst());
    }

    @Override
    public List<Integer> moves() {
        if (jumping >= 0) {
            return steps(jumping, 2);
        }
        for (int length = 2; length > 0; length--) {
            List<Integer> moves = new ArrayList<>();
            for (int square = 0; square < cells.length; square++) {
                if (isOwn(square)) {
                    moves.addAll(steps(square, length));
                }
            }
            if (!moves.isEmpty()) {
                return moves;
            }
        }
        return List.of();
    }

    /** The moves of one piece: jumps for a length of 2, or else plain steps. */
    private List<Integer> steps(int from, int length) {
        List<Integer> moves = new ArrayList<>();
        int forward = turn == 0 ? -1 : 1;
        for (int down = -1; down <= 1; down += 2) {
            for (int right = -1; right <= 1; right += 2) {
                int x = from % SIZE + right * length;
                int y = from / SIZE + down * length;
                if (kind(cells[from]) == MAN && down != forward || !isInside(x, y) || cells[y * SIZE + x] != EMPTY) {
                    continue;
                }
                if (length == 1 || isOther(from + down * SIZE + right)) {
                    moves.add(from + (y * SIZE + x) * 64);
                }
            }
        }
        return moves;
    }

    @Override
    public Board after(int move) {
        int from = origin(move);
        int to = target(move);
        byte[] next = copy();
        boolean isMan = kind(cells[from]) == MAN;
        boolean crowned = isMan && to / SIZE == (turn == 0 ? 0 : SIZE - 1);
        next[from] = EMPTY;
        next[to] = (byte) (crowned ? cells[from] - MAN + KING : cells[from]);
        if (isJump(move)) {
            next[(from + to) / 2] = EMPTY;
            DraughtsBoard further = new DraughtsBoard(next, turn, to, 0);
            if (!crowned && !further.moves().isEmpty()) {
                return further;
            }
        }
        return new DraughtsBoard(next, 1 - turn, -1, isMan || isJump(move) ? 0 : quietMoves + 1);
    }

    @Override
    public Outcome outcome() {
        if (moves().isEmpty()) {
            return new Outcome(Ending.NO_MOVES, 1 - turn);
        }
        return quietMoves >= QUIET_MOVES ? new Outcome(Ending.NO_PROGRESS, -1) : Outcome.NONE;
    }
}
