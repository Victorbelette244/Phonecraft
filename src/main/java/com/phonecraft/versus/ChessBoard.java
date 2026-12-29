package com.phonecraft.versus;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Chess with all its rules. It is a draw by itself when a position comes back for the third time, or after fifty moves by each
 * side without a capture or a pawn move. A move is from + to * 64, + what a pawn becomes * 4096.
 */
public final class ChessBoard extends Board {
    public static final int PAWN = 1;
    public static final int KNIGHT = 2;
    public static final int BISHOP = 3;
    public static final int ROOK = 4;
    public static final int QUEEN = 5;
    public static final int KING = 6;
    private static final int SIZE = 8;
    private static final int QUIET_MOVES = 100;
    private static final int REPETITIONS = 3;
    private static final int[][] STRAIGHT = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
    private static final int[][] DIAGONAL = {{1, -1}, {1, 1}, {-1, 1}, {-1, -1}};
    private static final int[][] ALL = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}, {1, -1}, {1, 1}, {-1, 1}, {-1, -1}};
    private static final int[][] JUMPS = {{1, -2}, {2, -1}, {2, 1}, {1, 2}, {-1, 2}, {-2, 1}, {-2, -1}, {-1, -2}};
    private static final String LETTERS = ".PNBRQK..pnbrqk";

    /** Where castling still can happen: K and Q for side 0, k and q for side 1. */
    private final String castling;
    /** The square that a pawn just jumped over, or -1. */
    private final int passed;
    private final int quietMoves;
    /** How often each position came up since the last capture or pawn move. */
    private final Map<String, Integer> seen;

    private ChessBoard(byte[] cells, int turn, String castling, int passed, int quietMoves, Map<String, Integer> before) {
        super(cells, turn);
        this.castling = castling;
        this.passed = passed;
        this.quietMoves = quietMoves;
        seen = quietMoves == 0 ? new HashMap<>() : new HashMap<>(before);
        seen.merge(key(), 1, Integer::sum);
    }

    static ChessBoard start() {
        return of("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq -");
    }

    /** Reads a position in the usual notation, of which the counts at the end are left out. */
    public static ChessBoard of(String notation) {
        String[] parts = notation.split(" ");
        byte[] cells = new byte[SIZE * SIZE];
        int square = 0;
        for (char letter : parts[0].toCharArray()) {
            if (Character.isDigit(letter)) {
                square += letter - '0';
            } else if (letter != '/') {
                cells[square++] = (byte) LETTERS.indexOf(letter);
            }
        }
        return new ChessBoard(cells, parts[1].equals("w") ? 0 : 1, parts[2], parts[3].equals("-") ? -1 : square(parts[3]), 0, Map.of());
    }

    /** The square with a name such as e4. */
    public static int square(String name) {
        return name.charAt(0) - 'a' + ('8' - name.charAt(1)) * SIZE;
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
        return move / 64 % 64;
    }

    /** What a pawn becomes with this move, or 0. */
    public static int promotion(int move) {
        return move / 4096;
    }

    /** What makes two positions the same. A pawn that nobody can take in passing makes no difference. */
    private String key() {
        StringBuilder key = new StringBuilder(80);
        for (byte cell : cells) {
            key.append(LETTERS.charAt(cell));
        }
        boolean matters = passed >= 0 && moves().stream().anyMatch(move -> target(move) == passed && kind(cells[origin(move)]) == PAWN);
        return key.append(turn).append(castling).append(matters ? passed : -1).toString();
    }

    // Attacks

    private boolean isAttacked(int square, int bySide) {
        int x = square % SIZE;
        int y = square / SIZE;
        int add = bySide * SECOND;
        for (int[] jump : JUMPS) {
            if (isPiece(x + jump[0], y + jump[1], KNIGHT + add)) {
                return true;
            }
        }
        for (int[] step : ALL) {
            if (isPiece(x + step[0], y + step[1], KING + add)) {
                return true;
            }
        }
        // The pawns of side 0 move up, so they attack from below.
        int below = bySide == 0 ? 1 : -1;
        return isPiece(x - 1, y + below, PAWN + add) || isPiece(x + 1, y + below, PAWN + add)
                || seesAlong(x, y, STRAIGHT, ROOK + add, QUEEN + add) || seesAlong(x, y, DIAGONAL, BISHOP + add, QUEEN + add);
    }

    private boolean isPiece(int x, int y, int piece) {
        return isInside(x, y) && cells[y * SIZE + x] == piece;
    }

    private boolean seesAlong(int fromX, int fromY, int[][] directions, int piece, int otherPiece) {
        for (int[] direction : directions) {
            int x = fromX + direction[0];
            int y = fromY + direction[1];
            while (isInside(x, y) && cells[y * SIZE + x] == EMPTY) {
                x += direction[0];
                y += direction[1];
            }
            if (isPiece(x, y, piece) || isPiece(x, y, otherPiece)) {
                return true;
            }
        }
        return false;
    }

    private static int king(byte[] cells, int side) {
        for (int square = 0; square < cells.length; square++) {
            if (cells[square] == KING + side * SECOND) {
                return square;
            }
        }
        return -1;
    }

    /** The square of the king that is in check, or -1. */
    public int checkedKing() {
        int king = king(cells, turn);
        return king >= 0 && isAttacked(king, 1 - turn) ? king : -1;
    }

    // Moves

    @Override
    public List<Integer> moves() {
        List<Integer> moves = new ArrayList<>();
        for (int from = 0; from < cells.length; from++) {
            if (!isOwn(from)) {
                continue;
            }
            switch (kind(cells[from])) {
                case PAWN -> addPawnMoves(moves, from);
                case KNIGHT -> addMoves(moves, from, JUMPS, 1);
                case BISHOP -> addMoves(moves, from, DIAGONAL, SIZE);
                case ROOK -> addMoves(moves, from, STRAIGHT, SIZE);
                case QUEEN -> addMoves(moves, from, ALL, SIZE);
                default -> {
                    addMoves(moves, from, ALL, 1);
                    addCastling(moves, from);
                }
            }
        }
        moves.removeIf(this::leavesKingInCheck);
        return moves;
    }

    private void addMoves(List<Integer> moves, int from, int[][] directions, int reach) {
        for (int[] direction : directions) {
            int x = from % SIZE + direction[0];
            int y = from / SIZE + direction[1];
            for (int step = 0; step < reach && isInside(x, y) && !isOwn(y * SIZE + x); step++) {
                moves.add(from + (y * SIZE + x) * 64);
                if (cells[y * SIZE + x] != EMPTY) {
                    break;
                }
                x += direction[0];
                y += direction[1];
            }
        }
    }

    private void addPawnMoves(List<Integer> moves, int from) {
        int x = from % SIZE;
        int y = from / SIZE;
        int forward = turn == 0 ? -1 : 1;
        int ahead = from + forward * SIZE;
        if (cells[ahead] == EMPTY) {
            addPawnMove(moves, from, ahead);
            if (y == (turn == 0 ? 6 : 1) && cells[ahead + forward * SIZE] == EMPTY) {
                addPawnMove(moves, from, ahead + forward * SIZE);
            }
        }
        for (int side = -1; side <= 1; side += 2) {
            if (isInside(x + side, y + forward) && (isOther(ahead + side) || ahead + side == passed)) {
                addPawnMove(moves, from, ahead + side);
            }
        }
    }

    private static void addPawnMove(List<Integer> moves, int from, int to) {
        if (to / SIZE != 0 && to / SIZE != SIZE - 1) {
            moves.add(from + to * 64);
            return;
        }
        for (int piece = QUEEN; piece >= KNIGHT; piece--) {
            moves.add(from + to * 64 + piece * 4096);
        }
    }

    private void addCastling(List<Integer> moves, int king) {
        if (isAttacked(king, 1 - turn)) {
            return;
        }
        if (castling.indexOf(turn == 0 ? 'K' : 'k') >= 0 && cells[king + 1] == EMPTY && cells[king + 2] == EMPTY
                && !isAttacked(king + 1, 1 - turn)) {
            moves.add(king + (king + 2) * 64);
        }
        if (castling.indexOf(turn == 0 ? 'Q' : 'q') >= 0 && cells[king - 1] == EMPTY && cells[king - 2] == EMPTY && cells[king - 3] == EMPTY
                && !isAttacked(king - 1, 1 - turn)) {
            moves.add(king + (king - 2) * 64);
        }
    }

    private byte[] cellsAfter(int move) {
        int from = origin(move);
        int to = target(move);
        byte[] next = copy();
        next[to] = (byte) (promotion(move) == 0 ? cells[from] : promotion(move) + turn * SECOND);
        next[from] = EMPTY;
        if (kind(cells[from]) == PAWN && to == passed) {
            next[from / SIZE * SIZE + to % SIZE] = EMPTY;
        }
        if (isCastling(move)) {
            int rook = to > from ? from + 3 : from - 4;
            next[(from + to) / 2] = cells[rook];
            next[rook] = EMPTY;
        }
        return next;
    }

    private boolean isCastling(int move) {
        return kind(cells[origin(move)]) == KING && Math.abs(origin(move) - target(move)) == 2;
    }

    private boolean leavesKingInCheck(int move) {
        ChessBoard next = new ChessBoard(cellsAfter(move), turn);
        int king = king(next.cells, turn);
        return king >= 0 && next.isAttacked(king, 1 - turn);
    }

    /** Only to look at which squares are attacked. */
    private ChessBoard(byte[] cells, int turn) {
        super(cells, turn);
        castling = "";
        passed = -1;
        quietMoves = 0;
        seen = Map.of();
    }

    @Override
    public Board after(int move) {
        int from = origin(move);
        int to = target(move);
        boolean pawn = kind(cells[from]) == PAWN;
        StringBuilder rights = new StringBuilder();
        for (char right : castling.toCharArray()) {
            int row = Character.isUpperCase(right) ? 56 : 0;
            int rook = row + (Character.toLowerCase(right) == 'k' ? 7 : 0);
            // A rook that was taken can no longer castle either.
            if (right != '-' && from != row + 4 && from != rook && to != rook) {
                rights.append(right);
            }
        }
        return new ChessBoard(cellsAfter(move), 1 - turn, rights.toString(), pawn && Math.abs(from - to) == 2 * SIZE ? (from + to) / 2 : -1,
                pawn || cells[to] != EMPTY ? 0 : quietMoves + 1, seen);
    }

    // The end

    @Override
    public Outcome outcome() {
        if (moves().isEmpty()) {
            return checkedKing() >= 0 ? new Outcome(Ending.CHECKMATE, 1 - turn) : new Outcome(Ending.STALEMATE, -1);
        }
        if (seen.get(key()) >= REPETITIONS) {
            return new Outcome(Ending.REPETITION, -1);
        }
        if (quietMoves >= QUIET_MOVES) {
            return new Outcome(Ending.NO_PROGRESS, -1);
        }
        return isTooFew() ? new Outcome(Ending.TOO_FEW_PIECES, -1) : Outcome.NONE;
    }

    /** Whether nobody can ever win: only kings, with one knight, or with bishops that are all on one color. */
    private boolean isTooFew() {
        int knights = 0;
        int bishops = 0;
        int colors = 0;
        for (int square = 0; square < cells.length; square++) {
            switch (kind(cells[square])) {
                case EMPTY, KING -> {}
                case KNIGHT -> knights++;
                case BISHOP -> {
                    bishops++;
                    colors |= 1 << (square % SIZE + square / SIZE) % 2;
                }
                default -> {
                    return false;
                }
            }
        }
        return knights + bishops <= 1 || knights == 0 && colors != 3;
    }
}
