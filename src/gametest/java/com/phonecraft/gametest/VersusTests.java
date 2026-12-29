package com.phonecraft.gametest;

import com.phonecraft.PhoneCraft;
import com.phonecraft.versus.Board;
import com.phonecraft.versus.ChessBoard;
import com.phonecraft.versus.DraughtsBoard;
import com.phonecraft.versus.Ending;
import com.phonecraft.versus.GameKind;
import com.phonecraft.versus.GemDropBoard;
import com.phonecraft.versus.Match;
import com.phonecraft.versus.MatchBook;
import java.util.List;
import java.util.Random;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(PhoneCraft.MOD_ID)
@PrefixGameTestTemplate(false)
public final class VersusTests {
    private VersusTests() {}

    /** How many ways there are to play on for a number of turns. For known positions, everyone knows the right answer. */
    private static long count(Board board, int turns) {
        if (turns == 0) {
            return 1;
        }
        long count = 0;
        for (int move : board.moves()) {
            Board next = board.after(move);
            count += count(next, next.turn() == board.turn() ? turns : turns - 1);
        }
        return count;
    }

    private static void counts(GameTestHelper helper, Board board, int... expected) {
        for (int i = 0; i < expected.length; i++) {
            long count = count(board, i + 1);
            helper.assertTrue(count == expected[i], count + " instead of " + expected[i] + " after " + (i + 1) + " turns");
        }
    }

    private static Board play(Board board, String... moves) {
        for (String name : moves) {
            int move = ChessBoard.square(name.substring(0, 2)) + ChessBoard.square(name.substring(2, 4)) * 64;
            if (!board.moves().contains(move)) {
                throw new IllegalArgumentException(name + " is not allowed");
            }
            board = board.after(move);
        }
        return board;
    }

    private static void ends(GameTestHelper helper, Board board, Ending ending, int winner) {
        helper.assertTrue(board.outcome().equals(new Board.Outcome(ending, winner)), board.outcome() + " instead of " + ending);
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void chessAllowsTheRightMoves(GameTestHelper helper) {
        counts(helper, GameKind.CHESS.start(), 20, 400, 8902);
        counts(helper, ChessBoard.of("r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq -"), 48, 2039);
        counts(helper, ChessBoard.of("8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8 w - -"), 14, 191, 2812);
        counts(helper, ChessBoard.of("r3k2r/Pppp1ppp/1b3nbN/nP6/BBP1P3/q4N2/Pp1P2PP/R2Q1RK1 w kq -"), 6, 264, 9467);
        counts(helper, ChessBoard.of("rnbq1k1r/pp1Pbppp/2p5/8/2B5/8/PPP1NnPP/RNBQK2R w KQ -"), 44, 1486);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void chessEndsWhenItShould(GameTestHelper helper) {
        ends(helper, play(GameKind.CHESS.start(), "f2f3", "e7e5", "g2g4", "d8h4"), Ending.CHECKMATE, 1);
        ends(helper, play(GameKind.CHESS.start(), "e2e4", "e7e5", "f1c4", "b8c6", "d1h5", "g8f6", "h5f7"), Ending.CHECKMATE, 0);
        ends(helper, ChessBoard.of("7k/5Q2/6K1/8/8/8/8/8 b - -"), Ending.STALEMATE, -1);
        ends(helper, ChessBoard.of("7k/8/6K1/8/8/8/8/6N1 b - -"), Ending.TOO_FEW_PIECES, -1);
        ends(helper, ChessBoard.of("7k/8/6K1/8/8/8/8/6R1 b - -"), Ending.NONE, -1);
        Board board = play(GameKind.CHESS.start(), "g1f3", "g8f6", "f3g1", "f6g8", "g1f3", "g8f6", "f3g1");
        ends(helper, board, Ending.NONE, -1);
        ends(helper, play(board, "f6g8"), Ending.REPETITION, -1);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void draughtsAllowTheRightMoves(GameTestHelper helper) {
        counts(helper, GameKind.DRAUGHTS.start(), 7, 49, 302, 1469, 7361);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void draughtsMustJumpOnAndCrown(GameTestHelper helper) {
        // Two jumps in a row, of which the second reaches the far side
        Board board = DraughtsBoard.of("........" + "..o....." + "........" + "..o.o..." + "...x...." + "........" + "......x." + "........", 0);
        helper.assertTrue(((DraughtsBoard) board).mustJump() && board.moves().size() == 2, "wrong jumps: " + board.moves());
        Board once = board.after(35 + 17 * 64);
        helper.assertTrue(once.turn() == 0 && once.moves().equals(List.of(17 + 3 * 64)), "does not jump on: " + once.moves());
        Board twice = once.after(17 + 3 * 64);
        helper.assertTrue(twice.turn() == 1 && twice.at(3) == DraughtsBoard.KING, "not crowned");
        helper.assertTrue(twice.at(26) == Board.EMPTY && twice.at(10) == Board.EMPTY && twice.at(28) != Board.EMPTY, "took the wrong ones");
        ends(helper, DraughtsBoard.of("x.......".repeat(1) + "........".repeat(7), 1), Ending.NO_MOVES, 0);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void gemsLineUp(GameTestHelper helper) {
        Board column = GameKind.GEM_DROP.replay(List.of(3, 4, 3, 4, 3, 4));
        ends(helper, column, Ending.NONE, -1);
        ends(helper, column.after(3), Ending.LINE, 0);
        helper.assertTrue(((GemDropBoard) column.after(3)).line().size() == 4 && column.after(3).moves().isEmpty(), "no line");
        ends(helper, GameKind.GEM_DROP.replay(List.of(0, 1, 1, 2, 2, 3, 2, 3, 3, 6, 3)), Ending.LINE, 0);
        ends(helper, GameKind.GEM_DROP.replay(List.of(6, 0, 6, 1, 6, 2, 5, 3)), Ending.LINE, 1);
        Board full = GameKind.GEM_DROP.replay(List.of(0, 0, 0, 0, 0, 0));
        helper.assertTrue(!full.moves().contains(0) && full.moves().size() == 6, "a full shaft takes more");
        helper.succeed();
    }

    /** Whatever is played, every game comes to an end, and a replay gives the same position. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void randomGamesEnd(GameTestHelper helper) {
        Random random = new Random(5);
        for (GameKind game : GameKind.values()) {
            for (int round = 0; round < 6; round++) {
                MatchBook book = new MatchBook();
                Match match = Match.invite(game, "2000001", "2000002").accept(round % 2 == 0);
                book.put(match);
                while (!match.isOver()) {
                    List<Integer> moves = book.board(match).moves();
                    match = book.play(match, moves.get(random.nextInt(moves.size())));
                }
                Board replayed = game.replay(match.moves());
                helper.assertTrue(replayed.outcome().equals(new Board.Outcome(match.ending(), match.winner())), "another end: " + match.ending());
                MatchBook loaded = MatchBook.load(book.save(new CompoundTag(), helper.getLevel().registryAccess()), helper.getLevel().registryAccess());
                helper.assertTrue(match.equals(loaded.find(match.id())), "not saved well");
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void finishedGamesMakeRoom(GameTestHelper helper) {
        MatchBook book = new MatchBook();
        for (int i = 0; i < MatchBook.MAX_MATCHES; i++) {
            helper.assertTrue(book.makeRoom("1"), "full too early");
            book.put(Match.invite(GameKind.CHESS, "1", "peer" + i).accept(false));
        }
        helper.assertTrue(!book.makeRoom("1") && book.makeRoom("peer0"), "no limit");
        Match over = book.of("1").getLast().end(Ending.RESIGNED, 0);
        book.put(over);
        helper.assertTrue(book.makeRoom("1") && !book.of("1").contains(over) && book.of(over.second()).size() == 1, "wrong game removed");
        book.hide(book.find(over.id()), over.second());
        helper.assertTrue(book.find(over.id()) == null, "kept for nobody");
        helper.succeed();
    }
}
