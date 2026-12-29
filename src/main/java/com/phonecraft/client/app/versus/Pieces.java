package com.phonecraft.client.app.versus;

import com.phonecraft.PhoneCraft;
import com.phonecraft.versus.Board;
import com.phonecraft.versus.GameKind;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

/** The pictures of the pieces. In the texture, each game has a row for either side. */
final class Pieces {
    static final int SIZE = 11;
    private static final ResourceLocation TEXTURE = PhoneCraft.id("textures/gui/versus.png");
    private static final int SHEET_WIDTH = SIZE * 6;
    private static final int SHEET_HEIGHT = SIZE * 6;

    private Pieces() {}

    /** Draws a piece in the middle of a square, as large as fits in whole pixels of its picture. */
    static void draw(GuiGraphics graphics, GameKind game, int piece, int x, int y, int square) {
        int size = Math.max(1, square / SIZE) * SIZE;
        int offset = (square - size) / 2;
        graphics.blit(TEXTURE, x + offset, y + offset, size, size, (Board.kind(piece) - 1) * SIZE,
                (game.ordinal() * 2 + Board.side(piece)) * SIZE, SIZE, SIZE, SHEET_WIDTH, SHEET_HEIGHT);
    }

    /** The piece that stands for a game, such as in a list. */
    static int emblem(GameKind game) {
        return switch (game) {
            case CHESS -> 2;
            case DRAUGHTS -> 2;
            case GEM_DROP -> 1;
        };
    }

    /** The piece that shows which side somebody plays. */
    static int sample(GameKind game, int side) {
        return (game == GameKind.CHESS ? 6 : 1) + side * Board.SECOND;
    }
}
