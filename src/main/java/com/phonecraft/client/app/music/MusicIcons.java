package com.phonecraft.client.app.music;

import net.minecraft.client.gui.GuiGraphics;

/** The buttons of the music player, in pixels. */
enum MusicIcons {
    PLAY("x......", "xxx....", "xxxxx..", "xxxxxxx", "xxxxx..", "xxx....", "x......"),
    PAUSE("xx...xx", "xx...xx", "xx...xx", "xx...xx", "xx...xx", "xx...xx", "xx...xx"),
    NEXT("x...x.xx", "xx..xxxx", "xxx.xxxx", "xxxxxxxx", "xxx.xxxx", "xx..xxxx", "x...x.xx"),
    PREVIOUS("xx.x...x", "xxxx..xx", "xxxx.xxx", "xxxxxxxx", "xxxx.xxx", "xxxx..xx", "xx.x...x"),
    SHUFFLE("......x..", "xx...xxx.", "..x.x.x..", "...x.....", "..x.x.x..", "xx...xxx.", "......x.."),
    REPEAT("......x..", ".xxxxxxx.", "x.....x..", "x.......x", "..x.....x", ".xxxxxxx.", "..x......"),
    REPEAT_ONE("......x..", ".xxxxxxx.", "x..x..x..", "x.xx....x", "..xx....x", ".xxxxxxx.", "..x......"),
    LESS(".......", ".......", ".......", "xxxxxxx", ".......", ".......", "......."),
    MORE("...x...", "...x...", "...x...", "xxxxxxx", "...x...", "...x...", "...x..."),
    CROSS("x...x", ".x.x.", "..x..", ".x.x.", "x...x");

    private final String[] rows;

    MusicIcons(String... rows) {
        this.rows = rows;
    }

    int width() {
        return rows[0].length();
    }

    int height() {
        return rows.length;
    }

    void draw(GuiGraphics graphics, int x, int y, int color) {
        draw(graphics, x, y, 1, color);
    }

    void draw(GuiGraphics graphics, int x, int y, int scale, int color) {
        for (int row = 0; row < rows.length; row++) {
            for (int start = 0; start < rows[row].length(); start++) {
                int end = start;
                while (end < rows[row].length() && rows[row].charAt(end) == 'x') {
                    end++;
                }
                if (end > start) {
                    graphics.fill(x + start * scale, y + row * scale, x + end * scale, y + (row + 1) * scale, color);
                    start = end;
                }
            }
        }
    }
}
