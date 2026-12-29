package com.phonecraft.tv;

/** How many units the interface of a television gets, from its size in blocks. */
public record TvSize(int width, int height) {
    /** The frame around the picture, in sixteenths of a block. */
    public static final int FRAME = 1;
    /** Apps count on at least the display of a phone held upright: 122 by 206. */
    private static final int MIN_WIDTH = 122;
    private static final int MIN_HEIGHT = 206;
    public static final int MAX_WIDTH = 480;
    public static final int MAX_HEIGHT = 420;

    /** A tablet lying on its side. Its app area is as high as that of a phone. */
    public static final TvSize TABLET = new TvSize(290, 206);
    public static final TvSize UPRIGHT_TABLET = new TvSize(TABLET.height, TABLET.width);
    /** The longest side of a tablet is a block, with a frame of half a sixteenth at each end. */
    static final double TABLET_SCALE = TABLET.width / 15.0;

    /** The display of a laptop, with room for a few windows. It is a little more than 11 sixteenths of a block wide. */
    public static final TvSize LAPTOP = new TvSize(448, 280);
    public static final double LAPTOP_SCALE = 40;

    /** A television with a desktop: about the room of a laptop, and at least enough for the menu with all apps. */
    public static final int MAX_DESKTOP_WIDTH = 560;
    private static final int DESKTOP_WIDTH = 340;
    private static final int DESKTOP_HEIGHT = 270;
    private static final int MIN_DESKTOP_WIDTH = 210;
    private static final int MIN_DESKTOP_HEIGHT = 250;

    /** The same as below, for a television that shows windows. */
    public static TvSize desktop(int columns, int rows) {
        double scale = desktopScale(columns, rows);
        return new TvSize(Math.min(MAX_DESKTOP_WIDTH, even(pixels(columns) * scale)), Math.min(MAX_HEIGHT, even(pixels(rows) * scale)));
    }

    public static double desktopScale(int columns, int rows) {
        double width = pixels(columns);
        double height = pixels(rows);
        double wanted = Math.max(DESKTOP_WIDTH / width, DESKTOP_HEIGHT / height);
        double filling = Math.min(wanted, Math.min(MAX_DESKTOP_WIDTH / width, MAX_HEIGHT / height));
        return Math.max(filling, Math.max(MIN_DESKTOP_WIDTH / width, MIN_DESKTOP_HEIGHT / height));
    }

    /** Very wide or high televisions get a picture that does not fill them, instead of an endless one. */
    public static TvSize of(int columns, int rows) {
        double scale = scale(columns, rows);
        return new TvSize(Math.min(MAX_WIDTH, even(pixels(columns) * scale)), Math.min(MAX_HEIGHT, even(pixels(rows) * scale)));
    }

    /** How many units there are in a sixteenth of a block. */
    public static double scale(int columns, int rows) {
        return Math.max((double) MIN_WIDTH / pixels(columns), (double) MIN_HEIGHT / pixels(rows));
    }

    private static int pixels(int blocks) {
        return blocks * 16 - 2 * FRAME;
    }

    private static int even(double size) {
        return (int) Math.round(size / 2) * 2;
    }
}
