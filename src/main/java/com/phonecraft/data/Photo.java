package com.phonecraft.data;

import java.nio.ByteBuffer;
import java.util.UUID;

/**
 * A picture as phones store it: a JPEG image. Apps lay every photo out as if it were 162 high, whatever its real size is.
 * Photos from before version 0.19.0 really have that size, and are a palette of 256 colors (three bytes each) followed by one
 * palette index per pixel. The server can check both without decoding images.
 */
public final class Photo {
    /** The width of a photo from the camera, and how much of the middle of a wider one an upright phone shows. */
    public static final int WIDTH = 122;
    /** Wide enough for a screenshot from any common screen. */
    public static final int MAX_WIDTH = 384;
    public static final int HEIGHT = 162;
    /** How many real pixels high a photo can be. */
    public static final int MAX_PIXELS_HIGH = 4 * HEIGHT;
    public static final int MAX_BYTES = 400_000;

    private static final int COLORS = 256;

    /** In real pixels. */
    public record Size(int width, int height) {
        /** The width in an app. */
        public int shownWidth() {
            return Math.clamp(Math.round((float) width * HEIGHT / height), WIDTH, MAX_WIDTH);
        }
    }

    private Photo() {}

    /** How wide a photo with this many pixels in height can be: the closest to what is asked for. */
    public static int pixelWidth(double width, int height) {
        return Math.clamp(Math.round(width), Math.ceilDiv(WIDTH * height, HEIGHT), MAX_WIDTH * height / HEIGHT);
    }

    public static boolean isValid(byte[] photo) {
        return photo.length <= MAX_BYTES && size(photo) != null;
    }

    /** Null if this is not a photo. */
    public static Size size(byte[] photo) {
        Size size = Jpeg.size(photo);
        if (size == null) {
            int width = (photo.length - COLORS * 3) / HEIGHT;
            return width >= WIDTH && width <= MAX_WIDTH && photo.length == oldBytes(width) ? new Size(width, HEIGHT) : null;
        }
        return size.height >= HEIGHT && size.height <= MAX_PIXELS_HIGH && pixelWidth(size.width, size.height) == size.width ? size : null;
    }

    /** The length of a photo from before version 0.19.0. */
    public static int oldBytes(int width) {
        return COLORS * 3 + width * HEIGHT;
    }

    /** The pixels as 0xRRGGBB by row, or null if the photo is damaged. */
    public static int[] pixels(byte[] photo) {
        Size size = size(photo);
        if (size == null || Jpeg.size(photo) != null) {
            return size == null ? null : Jpeg.decode(photo, size);
        }
        int[] pixels = new int[size.width * size.height];
        for (int i = 0; i < pixels.length; i++) {
            int color = (photo[COLORS * 3 + i] & 0xFF) * 3;
            pixels[i] = (photo[color] & 0xFF) << 16 | (photo[color + 1] & 0xFF) << 8 | photo[color + 2] & 0xFF;
        }
        return pixels;
    }

    /** The id of a screenshot that a player adds. Adding the same one again gives the same id, and so no second copy. */
    public static UUID screenshotId(UUID player, byte[] photo) {
        byte[] name = ByteBuffer.allocate(16 + photo.length).putLong(player.getMostSignificantBits())
                .putLong(player.getLeastSignificantBits()).put(photo).array();
        return UUID.nameUUIDFromBytes(name);
    }
}
