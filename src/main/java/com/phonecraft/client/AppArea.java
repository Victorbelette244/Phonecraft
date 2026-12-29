package com.phonecraft.client;

/** The size of the app area of the device in use, in units. */
public final class AppArea {
    /** The app area of a phone held upright. Lua apps can always count on at least this much. */
    public static final int UPRIGHT_WIDTH = 122;
    public static final int UPRIGHT_HEIGHT = 180;
    private static final int SHORT = 150;

    private AppArea() {}

    public static int width() {
        return Device.current().appWidth;
    }

    public static int height() {
        return Device.current().appHeight;
    }

    /** Whether there is so little height, as on a phone on its side, that pages need to use the width instead. */
    public static boolean isShort() {
        return height() < SHORT;
    }
}
