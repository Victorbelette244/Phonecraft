package com.phonecraft.lua;

/** The 16 colors for icons and sprites, named by the hexadecimal digits 0 to f. */
public final class PixelArt {
    static final String[] NAMES = {"black", "navy", "purple", "green", "brown", "darkgray", "lightgray", "white",
            "red", "orange", "yellow", "lime", "blue", "gray", "pink", "peach"};
    static final int[] COLORS = {0x14161B, 0x22306B, 0x7C3F86, 0x2F7A35, 0x8A5A34, 0x4B5266, 0xB7BFD4, 0xFFFFFF,
            0xE0485A, 0xFF9A3C, 0xFFE26B, 0x66C84E, 0x3D8EE0, 0x7D869C, 0xF58AC0, 0xFFD0A6};

    private PixelArt() {}

    /** The color of a sprite character with full opacity, or 0 for a transparent pixel. */
    public static int color(char digit) {
        int index = Character.digit(digit, 16);
        return index < 0 ? 0 : 0xFF000000 | COLORS[index];
    }
}
