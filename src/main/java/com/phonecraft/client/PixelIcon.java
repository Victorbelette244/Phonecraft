package com.phonecraft.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** Small one-colored pictures for buttons that are too narrow for words. */
public enum PixelIcon {
    SEND("x........", "xxx......", ".xxxxx...", "..xx..xxx", "..xxxxxxx", "..xx..xxx", ".xxxxx...", "xxx......", "x........"),
    EDIT(".......x.", "......xxx", ".....x.xx", "....x.x..", "...x.x...", "..x.x....", ".x.x.....", ".xx......", "x........"),
    WALLPAPER("xxxxxxxxx", "x.......x", "x.xx....x", "x.xx..x.x", "x....xxxx", "x.x.xxxxx", "xxxxxxxxx", "xxxxxxxxx", "xxxxxxxxx"),
    DELETE("...xxx...", "xxxxxxxxx", ".........", ".xxxxxxx.", ".x.x.x.x.", ".x.x.x.x.", ".x.x.x.x.", ".xxxxxxx.", ".xxxxxxx."),
    UNDO("...x.....", "..xx.....", ".xxxxxx..", "..xx...x.", "...x....x", "........x", "........x", ".......x.", "..xxxxx.."),
    TURN("......x..", "......xx.", "..xxxxxxx", ".x....xx.", "x.....x..", "x........", "x.......x", ".x.....x.", "..xxxxx.."),
    MIRROR("....x....", "..x...x..", ".xx.x.xx.", "xxx...xxx", "xxx.x.xxx", "xxx...xxx", ".xx.x.xx.", "..x...x..", "....x...."),
    CUT("..x......", "..x......", "xxxxxxx..", "..x...x..", "..x...x..", "..x...x..", "..xxxxxxx", "......x..", "......x.."),
    LIGHT("....x....", ".x.....x.", "...xxx...", "..xxxxx..", "x.xxxxx.x", "..xxxxx..", "...xxx...", ".x.....x.", "....x...."),
    FILTER("...xxx...", "..x...x..", "..x...x..", ".xxx.xxx.", "x..xxx..x", "x..x.x..x", "x...x...x", ".xxx.xxx.", "........."),
    DRAW("......xxx", ".....xxxx", "....xxxx.", "...xxxx..", "...xxx...", ".xx.x....", "xxxx.....", "xxxx.....", "xxx......"),
    PHOTO(".........", "..xxx....", "xxxxxxxxx", "xxx...xxx", "xx..x..xx", "xx.xxx.xx", "xx..x..xx", "xxx...xxx", "xxxxxxxxx"),
    SHARE("......xx.", ".....xxxx", "...xx.xx.", ".xx......", "xxxx.....", ".xx......", "...xx.xx.", ".....xxxx", "......xx."),
    PLUS(".........", "....x....", "....x....", "....x....", ".xxxxxxx.", "....x....", "....x....", "....x....", "........."),
    MINUS(".........", ".........", ".........", ".........", ".xxxxxxx.", ".........", ".........", ".........", "........."),
    UP(".........", ".........", "....x....", "...xxx...", "..xxxxx..", ".xxxxxxx.", ".........", ".........", "........."),
    DOWN(".........", ".........", ".........", ".xxxxxxx.", "..xxxxx..", "...xxx...", "....x....", ".........", "........."),
    LEFT(".........", ".....x...", "....xx...", "...xxx...", "..xxxx...", "...xxx...", "....xx...", ".....x...", "........."),
    RIGHT(".........", "...x.....", "...xx....", "...xxx...", "...xxxx..", "...xxx...", "...xx....", "...x.....", "........."),
    PLAY(".x.......", ".xxx.....", ".xxxxx...", ".xxxxxxx.", ".xxxxxxxx", ".xxxxxxx.", ".xxxxx...", ".xxx.....", ".x......."),
    PAUSE(".........", ".xxx.xxx.", ".xxx.xxx.", ".xxx.xxx.", ".xxx.xxx.", ".xxx.xxx.", ".xxx.xxx.", ".xxx.xxx.", "........."),
    CALL(".xx......", "xxx......", "xxxx.....", ".xx......", ".xx......", "..xx..x..", "...xxxxx.", "....xxxxx", "......xx."),
    HANG_UP(".........", ".........", "..xxxxx..", ".xxxxxxx.", "xxx...xxx", "xxx...xxx", ".xx...xx.", ".........", "........."),
    MICROPHONE("...xxx...", "...xxx...", "...xxx...", ".x.xxx.x.", ".x.xxx.x.", ".x.....x.", "..xxxxx..", "....x....", "..xxxxx.."),
    MICROPHONE_OFF("x..xxx...", ".x.xxx...", "..xxxx...", ".x.xxx.x.", ".x.xxx.x.", ".x...x.x.", "..xxxxx..", "....x..x.", "..xxxxx.x"),
    VIDEO(".........", ".........", "xxxxxx..x", "xxxxxx.xx", "xxxxxxxxx", "xxxxxx.xx", "xxxxxx..x", ".........", "........."),
    VIDEO_OFF("x........", ".x.......", "x.xxxx..x", "xx.xxx.xx", "xxx.xxxxx", "xxxx.x.xx", "xxxxx...x", "......x..", ".......x."),
    KEYPAD(".........", "xx.xx.xx.", "xx.xx.xx.", ".........", "xx.xx.xx.", "xx.xx.xx.", ".........", "xx.xx.xx.", "xx.xx.xx."),
    BELL("....x....", "...xxx...", "..xxxxx..", "..xxxxx..", "..xxxxx..", ".xxxxxxx.", "xxxxxxxxx", ".........", "...xxx..."),
    CLOCK("..xxxxx..", ".x.....x.", "x...x...x", "x...x...x", "x...xxx.x", "x.......x", "x.......x", ".x.....x.", "..xxxxx.."),
    PERSON("...xxx...", "..xxxxx..", "..xxxxx..", "...xxx...", ".........", ".xxxxxxx.", "xxxxxxxxx", "xxxxxxxxx", "xxxxxxxxx");

    private static final int SIZE = 9;
    private static final int LABEL_HEIGHT = 13;

    private final String[] rows;

    PixelIcon(String... rows) {
        this.rows = rows;
    }

    public void draw(GuiGraphics graphics, int x, int y, int color) {
        for (int row = 0; row < rows.length; row++) {
            for (int start = rows[row].indexOf('x'); start >= 0; start = rows[row].indexOf('x', start)) {
                int end = start;
                while (end < rows[row].length() && rows[row].charAt(end) == 'x') {
                    end++;
                }
                graphics.fill(x + start, y + row, x + end, y + row + 1, color);
                start = end;
            }
        }
    }

    public void drawIn(GuiGraphics graphics, Area area, int color) {
        draw(graphics, area.x() + (area.width() - SIZE) / 2, area.y() + (area.height() - 2 - SIZE) / 2, color);
    }

    /** A button with words if they fit, or else with this icon. Then the words show above it while the mouse is on it. */
    public void button(GuiGraphics graphics, Area area, Component label, int mouseX, int mouseY) {
        if (fits(area, label)) {
            PhoneDraw.button(graphics, area, label, mouseX, mouseY);
            return;
        }
        PhoneDraw.button(graphics, area, Component.empty(), mouseX, mouseY);
        drawIn(graphics, area, Theme.onAccent());
        if (area.contains(mouseX, mouseY)) {
            label(graphics, area, label);
        }
    }

    /** Whether a button this large shows words. */
    public static boolean fits(Area area, Component label) {
        return PhoneDraw.width(label) <= area.width() - 4;
    }

    /** Words in a small box just above something, within the app. */
    public static void label(GuiGraphics graphics, Area area, Component label) {
        int width = Math.min(PhoneDraw.width(label) + 8, AppArea.width());
        int x = Math.clamp(area.x() + (area.width() - width) / 2, 0, AppArea.width() - width);
        int y = area.y() >= LABEL_HEIGHT + 1 ? area.y() - LABEL_HEIGHT - 1 : area.y() + area.height() + 1;
        graphics.fill(x, y, x + width, y + LABEL_HEIGHT, 0xE014161B);
        PhoneDraw.centered(graphics, label, x + width / 2, y + 2, width - 4, 0xFFFFFFFF, false);
    }
}
