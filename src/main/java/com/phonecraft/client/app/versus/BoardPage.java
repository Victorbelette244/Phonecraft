package com.phonecraft.client.app.versus;

import com.mojang.blaze3d.systems.RenderSystem;
import com.phonecraft.client.AppArea;
import com.phonecraft.client.Area;
import com.phonecraft.client.ClientPhone;
import com.phonecraft.client.PhoneDraw;
import com.phonecraft.client.RingtonePlayer;
import com.phonecraft.client.Theme;
import com.phonecraft.network.VersusPackets.Challenge;
import com.phonecraft.network.VersusPackets.MatchInfo;
import com.phonecraft.network.VersusPackets.UseMatch;
import com.phonecraft.network.VersusPackets.UseMatch.Action;
import com.phonecraft.versus.Board;
import com.phonecraft.versus.ChessBoard;
import com.phonecraft.versus.DraughtsBoard;
import com.phonecraft.versus.GameKind;
import com.phonecraft.versus.GemDropBoard;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;

/** A game that is going on, or over: the board, how it stands, and buttons. */
final class BoardPage {
    private static final int LIGHT_SQUARE = 0xFFD9C39A;
    private static final int DARK_SQUARE = 0xFF7D6248;
    private static final int LAST_MOVE = 0x5558C4F0;
    private static final int SELECTED = 0x9958C4F0;
    private static final int TARGET = 0xCC2E9E62;
    private static final int CHECK = 0xA0E0303C;
    private static final int STONE = 0xFF8C8577;
    private static final int STONE_EDGE = 0xFF6A6458;
    private static final int SHAFT = 0xFF1C1B22;
    private static final int[] PROMOTIONS = {ChessBoard.QUEEN, ChessBoard.ROOK, ChessBoard.BISHOP, ChessBoard.KNIGHT};
    private static final int SLIDE_MILLIS = 180;
    private static final int FALL_MILLIS_PER_SQUARE = 55;
    private static final int BUTTON = 16;
    private static final int LINE = 10;

    private record Button(Component label, Area area, Runnable action) {}

    /** Where things are. The panel is beside the board, or null if there is only room below it. */
    private record Layout(int x, int y, int square, Area panel) {}

    private final UUID id;
    private final Runnable onLeave;
    private int selected = -1;
    /** The move of a pawn for which the player still has to choose a piece, or -1. */
    private int promoting = -1;
    /** The move that shows here before the server has answered, or -1, and what the game was then. */
    private int pending = -1;
    private MatchInfo pendingIn;
    private boolean confirmResign;
    private int shownMoves = -1;
    private long movedAt;

    BoardPage(UUID id, Runnable onLeave) {
        this.id = id;
        this.onLeave = onLeave;
    }

    // How it stands

    private List<Integer> moves(MatchInfo match) {
        if (pendingIn != match) {
            pending = -1;
        }
        if (pending < 0) {
            return match.moves();
        }
        List<Integer> moves = new ArrayList<>(match.moves());
        moves.add(pending);
        return moves;
    }

    private Board board(MatchInfo match) {
        Board board = Matches.board(match);
        return pendingIn == match && pending >= 0 ? board.after(pending) : board;
    }

    private boolean mayMove(MatchInfo match) {
        return !match.isOver() && !(pendingIn == match && pending >= 0) && Matches.board(match).turn() == match.side();
    }

    static Component result(MatchInfo match) {
        return Component.translatable("phonecraft.versus." + (match.winner() < 0 ? "draw" : match.winner() == match.side() ? "won" : "lost"));
    }

    private Component status(MatchInfo match, Board board) {
        if (match.isOver()) {
            return result(match);
        }
        if (board.turn() != match.side()) {
            return Component.translatable("phonecraft.versus.their_turn");
        }
        boolean check = board instanceof ChessBoard chess && chess.checkedKing() >= 0;
        return Component.translatable(check ? "phonecraft.versus.check" : "phonecraft.versus.your_turn");
    }

    /** The second line, which can be empty. */
    private Component details(MatchInfo match, Board board) {
        if (match.isOver()) {
            String ending = match.ending().name().toLowerCase(Locale.ROOT);
            return Component.translatable("phonecraft.versus.ending." + ending + (ending.equals("resigned") && match.winner() != match.side() ? ".you" : ""));
        }
        if (match.otherOffer()) {
            return Component.translatable("phonecraft.versus.they_offer");
        }
        if (match.ownOffer()) {
            return Component.translatable("phonecraft.versus.you_offer");
        }
        return board.turn() == match.side() && board instanceof DraughtsBoard draughts && draughts.mustJump()
                ? Component.translatable("phonecraft.versus.must_jump") : Component.empty();
    }

    // Places

    private static Layout layout(Board board) {
        int width = AppArea.width();
        int height = AppArea.height();
        if (AppArea.isShort() || width > height * 5 / 4) {
            int square = Math.min((height - 4) / board.height(), (width - 74) / board.width());
            int right = 4 + square * board.width() + 6;
            return new Layout(4, (height - square * board.height()) / 2, square, new Area(right, 4, width - right - 4, height - 8));
        }
        int square = Math.min((width - 2) / board.width(), (height - 58) / board.height());
        return new Layout((width - square * board.width()) / 2, 29 + (height - 58 - square * board.height()) / 2, square, null);
    }

    private static boolean isFlipped(MatchInfo match) {
        return match.side() == 1 && match.game() != GameKind.GEM_DROP;
    }

    private static Area square(MatchInfo match, Board board, Layout layout, int square) {
        int at = isFlipped(match) ? board.width() * board.height() - 1 - square : square;
        return new Area(layout.x + at % board.width() * layout.square, layout.y + at / board.width() * layout.square, layout.square, layout.square);
    }

    private static int squareAt(MatchInfo match, Board board, Layout layout, double x, double y) {
        for (int square = 0; square < board.width() * board.height(); square++) {
            if (square(match, board, layout, square).contains(x, y)) {
                return square;
            }
        }
        return -1;
    }

    private static Area promotionArea(Layout layout, int index) {
        int size = Math.max(layout.square, 22);
        return new Area(layout.x + layout.square * 4 - size * 2 + index * size, layout.y + layout.square * 4 - size / 2, size, size);
    }

    private List<Button> buttons(MatchInfo match, Layout layout) {
        Area first;
        Area second;
        if (layout.panel == null) {
            int width = (AppArea.width() - 10) / 2;
            first = new Area(4, AppArea.height() - BUTTON - 2, width, BUTTON);
            second = new Area(6 + width, first.y(), width, BUTTON);
        } else {
            Area panel = layout.panel;
            second = new Area(panel.x(), panel.y() + panel.height() - BUTTON, panel.width(), BUTTON);
            first = new Area(panel.x(), second.y() - BUTTON - 2, panel.width(), BUTTON);
        }
        if (match.isOver()) {
            return List.of(new Button(Component.translatable("phonecraft.versus.rematch"), first, () -> {
                        ClientPhone.send(own -> new Challenge(own, match.peer(), match.game()));
                        onLeave.run();
                    }),
                    new Button(Component.translatable("phonecraft.versus.remove"), second, () -> {
                        use(Action.REMOVE, 0);
                        onLeave.run();
                    }));
        }
        List<Button> buttons = new ArrayList<>();
        if (!match.ownOffer()) {
            buttons.add(new Button(Component.translatable(match.otherOffer() ? "phonecraft.versus.accept_draw" : "phonecraft.versus.offer_draw"), first,
                    () -> use(Action.DRAW, match.moves().size())));
        }
        buttons.add(new Button(Component.translatable(confirmResign ? "phonecraft.gallery.confirm" : "phonecraft.versus.resign"), second, () -> {
            if (confirmResign) {
                use(Action.RESIGN, 0);
            }
            confirmResign = !confirmResign;
        }));
        return buttons;
    }

    private void use(Action action, int value) {
        ClientPhone.send(own -> new UseMatch(own, id, action, value));
    }

    // Drawing

    void render(GuiGraphics graphics, MatchInfo match, int mouseX, int mouseY) {
        Matches.show(id);
        Board board = board(match);
        List<Integer> moves = moves(match);
        if (shownMoves >= 0 && moves.size() > shownMoves) {
            movedAt = System.currentTimeMillis();
            selected = -1;
            promoting = -1;
        }
        shownMoves = moves.size();
        Layout layout = layout(board);
        renderText(graphics, match, board, layout);
        if (match.game() == GameKind.GEM_DROP) {
            renderShafts(graphics, match, (GemDropBoard) board, moves, layout, mouseX, mouseY);
        } else {
            renderSquares(graphics, match, board, moves, layout);
        }
        for (Button button : buttons(match, layout)) {
            PhoneDraw.button(graphics, button.area, button.label, mouseX, mouseY);
        }
        if (promoting >= 0) {
            for (int i = 0; i < PROMOTIONS.length; i++) {
                Area area = promotionArea(layout, i);
                PhoneDraw.row(graphics, area, area.contains(mouseX, mouseY));
                Pieces.draw(graphics, match.game(), PROMOTIONS[i] + match.side() * Board.SECOND, area.x(), area.y() - 1, area.width());
            }
        }
    }

    private void renderText(GuiGraphics graphics, MatchInfo match, Board board, Layout layout) {
        Component peer = Component.literal(ClientPhone.nameOf(match.peer()));
        Component status = status(match, board);
        Component details = details(match, board);
        int sample = Pieces.sample(match.game(), match.side());
        int color = Matches.isWaiting(match) ? Theme.highlight() : Theme.text();
        if (layout.panel == null) {
            PhoneDraw.header(graphics, peer);
            int width = Math.min(PhoneDraw.width(status), AppArea.width() - 20) + Pieces.SIZE + 3;
            int x = (AppArea.width() - width) / 2;
            Pieces.draw(graphics, match.game(), sample, x, 17, Pieces.SIZE);
            PhoneDraw.text(graphics, status, x + Pieces.SIZE + 3, 18, AppArea.width() - 20, color);
            PhoneDraw.centered(graphics, details, AppArea.width() / 2, AppArea.height() - BUTTON - 13, AppArea.width() - 6, Theme.muted(), false);
            return;
        }
        Area panel = layout.panel;
        PhoneDraw.text(graphics, peer, panel.x(), panel.y(), panel.width(), Theme.accentText());
        PhoneDraw.text(graphics, VersusApp.title(match.game()), panel.x(), panel.y() + LINE, panel.width(), Theme.muted());
        Pieces.draw(graphics, match.game(), sample, panel.x(), panel.y() + 2 * LINE + 3, Pieces.SIZE);
        int y = panel.y() + 2 * LINE + 4;
        for (FormattedCharSequence line : PhoneDraw.wrap(status.getString(), panel.width() - Pieces.SIZE - 3)) {
            PhoneDraw.line(graphics, line, panel.x() + Pieces.SIZE + 3, y, color);
            y += LINE;
        }
        y += 2;
        for (FormattedCharSequence line : PhoneDraw.wrap(details.getString(), panel.width())) {
            if (y + LINE <= panel.y() + panel.height() - 2 * BUTTON - 2) {
                PhoneDraw.line(graphics, line, panel.x(), y, Theme.muted());
            }
            y += LINE;
        }
    }

    private void renderSquares(GuiGraphics graphics, MatchInfo match, Board board, List<Integer> moves, Layout layout) {
        int last = moves.isEmpty() ? -1 : moves.getLast();
        int from = last < 0 ? -1 : board.origin(last);
        int to = last < 0 ? -1 : board.target(last);
        int checked = board instanceof ChessBoard chess ? chess.checkedKing() : -1;
        int count = board.width() * board.height();
        for (int square = 0; square < count; square++) {
            Area area = square(match, board, layout, square);
            fill(graphics, area, (square % board.width() + square / board.width()) % 2 == 0 ? LIGHT_SQUARE : DARK_SQUARE);
            if (square == from || square == to) {
                fill(graphics, area, LAST_MOVE);
            }
            if (square == selected) {
                fill(graphics, area, SELECTED);
            }
            if (square == checked) {
                fill(graphics, area, CHECK);
            }
        }
        double progress = Mth.clamp((System.currentTimeMillis() - movedAt) / (double) SLIDE_MILLIS, 0, 1);
        for (int square = 0; square < count; square++) {
            if (board.at(square) != Board.EMPTY && !(square == to && progress < 1)) {
                Area area = square(match, board, layout, square);
                Pieces.draw(graphics, match.game(), board.at(square), area.x(), area.y(), layout.square);
            }
        }
        if (to >= 0 && progress < 1) {
            Area start = square(match, board, layout, from);
            Area end = square(match, board, layout, to);
            Pieces.draw(graphics, match.game(), board.at(to), (int) Mth.lerp(progress, start.x(), end.x()),
                    (int) Mth.lerp(progress, start.y(), end.y()), layout.square);
        }
        if (!mayMove(match)) {
            return;
        }
        boolean mustJump = board instanceof DraughtsBoard draughts && draughts.mustJump();
        for (int move : board.moves()) {
            if (board.origin(move) == selected) {
                Area area = square(match, board, layout, board.target(move));
                int dot = Math.max(4, layout.square / 3);
                int inset = (layout.square - dot) / 2;
                if (board.at(board.target(move)) == Board.EMPTY) {
                    graphics.fill(area.x() + inset, area.y() + inset, area.x() + inset + dot, area.y() + inset + dot, TARGET);
                } else {
                    graphics.renderOutline(area.x(), area.y(), layout.square, layout.square, TARGET);
                }
            } else if (mustJump && selected < 0) {
                Area area = square(match, board, layout, board.origin(move));
                graphics.renderOutline(area.x(), area.y(), layout.square, layout.square, TARGET);
            }
        }
    }

    private void renderShafts(GuiGraphics graphics, MatchInfo match, GemDropBoard board, List<Integer> moves, Layout layout, int mouseX, int mouseY) {
        int size = layout.square;
        int width = size * board.width();
        int height = size * board.height();
        graphics.fill(layout.x, layout.y, layout.x + width, layout.y + height, SHAFT);
        // The square of the last gem is where the highest gem in its shaft is.
        int landed = -1;
        if (!moves.isEmpty()) {
            landed = moves.getLast();
            while (board.at(landed) == Board.EMPTY) {
                landed += board.width();
            }
        }
        List<Integer> line = board.line();
        boolean blink = System.currentTimeMillis() / 350 % 2 == 0;
        for (int square = 0; square < board.width() * board.height(); square++) {
            if (board.at(square) == Board.EMPTY) {
                continue;
            }
            Area area = square(match, board, layout, square);
            int y = area.y();
            if (square == landed) {
                y = (int) Math.min(y, layout.y + (System.currentTimeMillis() - movedAt) * size / FALL_MILLIS_PER_SQUARE);
            }
            if (line.contains(square) && blink) {
                fill(graphics, area, 0xFF6B5A1E);
            }
            Pieces.draw(graphics, match.game(), board.at(square), area.x(), y, size);
        }
        int shaft = mayMove(match) && new Area(layout.x, layout.y, width, height).contains(mouseX, mouseY) ? (mouseX - layout.x) / size : -1;
        if (shaft >= 0 && board.moves().contains(shaft)) {
            Area area = square(match, board, layout, board.target(shaft));
            graphics.setColor(1, 1, 1, 0.4F);
            RenderSystem.enableBlend();
            Pieces.draw(graphics, match.game(), Pieces.sample(match.game(), match.side()), area.x(), area.y(), size);
            RenderSystem.disableBlend();
            graphics.setColor(1, 1, 1, 1);
        }
        for (int x = 0; x <= board.width(); x++) {
            int left = Math.clamp(layout.x + x * size - 1, layout.x, layout.x + width - 2);
            graphics.fill(left, layout.y, left + 2, layout.y + height, STONE);
        }
        for (int y = 0; y <= board.height(); y++) {
            int top = Math.clamp(layout.y + y * size - 1, layout.y, layout.y + height - 2);
            graphics.fill(layout.x, top, layout.x + width, top + 1, STONE);
            graphics.fill(layout.x, top + 1, layout.x + width, top + 2, STONE_EDGE);
        }
    }

    private static void fill(GuiGraphics graphics, Area area, int color) {
        graphics.fill(area.x(), area.y(), area.x() + area.width(), area.y() + area.height(), color);
    }

    // Input

    void click(MatchInfo match, double x, double y) {
        Board board = board(match);
        Layout layout = layout(board);
        if (promoting >= 0) {
            for (int i = 0; i < PROMOTIONS.length; i++) {
                if (promotionArea(layout, i).contains(x, y)) {
                    play(match, promoting % 4096 + PROMOTIONS[i] * 4096);
                    return;
                }
            }
            promoting = -1;
            return;
        }
        for (Button button : buttons(match, layout)) {
            if (button.area.contains(x, y)) {
                RingtonePlayer.tap();
                button.action.run();
                return;
            }
        }
        confirmResign = false;
        int square = squareAt(match, board, layout, x, y);
        if (square < 0 || !mayMove(match)) {
            selected = -1;
            return;
        }
        if (match.game() == GameKind.GEM_DROP) {
            if (board.moves().contains(square % board.width())) {
                play(match, square % board.width());
            }
            return;
        }
        for (int move : board.moves()) {
            if (board.origin(move) == selected && board.target(move) == square) {
                if (match.game() == GameKind.CHESS && ChessBoard.promotion(move) > 0) {
                    promoting = move;
                } else {
                    play(match, move);
                }
                return;
            }
        }
        boolean canMove = square != selected && board.moves().stream().anyMatch(move -> board.origin(move) == square);
        selected = canMove ? square : -1;
        if (canMove) {
            RingtonePlayer.tap();
        }
    }

    private void play(MatchInfo match, int move) {
        RingtonePlayer.note("hat", 12);
        pending = move;
        pendingIn = match;
        use(Action.MOVE, move);
    }

    /** Takes back what the player was choosing. Returns false if that was nothing. */
    boolean back() {
        boolean was = promoting >= 0;
        promoting = -1;
        return was;
    }
}
