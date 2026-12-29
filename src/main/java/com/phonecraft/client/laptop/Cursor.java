package com.phonecraft.client.laptop;

import com.phonecraft.client.Theme;
import com.phonecraft.data.PhoneSettings;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** The mouse of a laptop, drawn in pixels: X is its edge, o its inside, and in the sword b, h and g are the blade, the hilt and the grip. */
public enum Cursor {
    ARROW(0, 0, "X", "XX", "XoX", "XooX", "XoooX", "XooooX", "XoooooX", "XooooooX", "XooooXXXX", "XooXooX", "XoX XooX", "XX  XooX", "     XX"),
    HAND(3, 0, "   XX", "  XooX", "  XooX", "  XooXXX", "  XooXooXX", " XXooXooXoX", "XoXooooooooX", "XooooooooooX", " XoooooooooX", "  XooooooooX", "  XoooooooX", "   XooooooX", "   XXXXXXXX"),
    TEXT(3, 5, "XXX XXX", "XooXooX", "XXXoXXX", "  XoX", "  XoX", "  XoX", "  XoX", "  XoX", "XXXoXXX", "XooXooX", "XXX XXX"),
    MOVE(6, 6, "      X", "     XoX", "    XoooX", "   XXXoXXX", "  XX XoX XX", " XoXXXoXXXoX", "XoooooooooooX", " XoXXXoXXXoX", "  XX XoX XX", "   XXXoXXX", "    XoooX", "     XoX", "      X"),
    WIDTH(6, 3, "   X     X", "  XX     XX", " XoXXXXXXXoX", "XoooooooooooX", " XoXXXXXXXoX", "  XX     XX", "   X     X"),
    HEIGHT(3, 6, "   X", "  XoX", " XoooX", "XXXoXXX", "  XoX", "  XoX", "  XoX", "  XoX", "  XoX", "XXXoXXX", " XoooX", "  XoX", "   X"),
    /** From the top left to the bottom right. */
    DIAGONAL(5, 5, "XXXXXX", "XooooX", "XoooX", "XooooX", "XoXoooX   X", "XX XoooX XX", "X   XoooXoX", "     XooooX", "      XoooX", "     XooooX", "     XXXXXX"),
    OTHER_DIAGONAL(5, 5, "     XXXXXX", "     XooooX", "      XoooX", "     XooooX", "X   XoooXoX", "XX XoooX XX", "XoXoooX   X", "XooooX", "XoooX", "XooooX", "XXXXXX");

    private static final String[] SWORD = {"XXX", "XbbX", "XbbbX", " XbbbX", "  XbbbX  XX", "   XbbbXXgX", "    XbbbgX", "     XbgX", "    XXgXhX", "    XgXXhhX", "    XXX XhhX", "         XXX"};
    private static final int SWORD_LOOK = 4;

    private final int tipX;
    private final int tipY;
    private final String[] rows;

    Cursor(int tipX, int tipY, String... rows) {
        this.tipX = tipX;
        this.tipY = tipY;
        this.rows = rows;
    }

    static Component title(int look) {
        return Component.translatable("phonecraft.cursor." + look);
    }

    /** Draws it with its tip at a place, which can be between two units, so that it moves smoothly. */
    public void draw(GuiGraphics graphics, double x, double y, PhoneSettings settings) {
        int look = settings.cursor();
        graphics.pose().pushPose();
        graphics.pose().translate(x - tipX, y - tipY, 0);
        draw(graphics, this == ARROW && look == SWORD_LOOK ? SWORD : rows, look, 0xFF000000 | settings.accent());
        graphics.pose().popPose();
    }

    private static void draw(GuiGraphics graphics, String[] rows, int look, int accent) {
        for (int row = 0; row < rows.length; row++) {
            for (int i = 0; i < rows[row].length(); i++) {
                if (rows[row].charAt(i) != ' ') {
                    graphics.fill(i, row, i + 1, row + 1, color(rows[row].charAt(i), look, accent));
                }
            }
        }
    }

    private static int color(char part, int look, int accent) {
        return switch (part) {
            case 'b' -> 0xFF4AEDD9;
            case 'g' -> 0xFF1E8A7C;
            case 'h' -> 0xFF8A6A3A;
            case 'X' -> look == 1 ? 0xFFFFFFFF : look == 3 ? 0xFF5A3A00 : 0xFF14161B;
            default -> switch (look) {
                case 1 -> 0xFF14161B;
                case 2 -> Theme.mix(accent, 0xFFFFFFFF, 0.15);
                case 3 -> 0xFFFFD23E;
                default -> 0xFFFFFFFF;
            };
        };
    }
}
