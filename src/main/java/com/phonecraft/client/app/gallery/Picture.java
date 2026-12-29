package com.phonecraft.client.app.gallery;

import com.phonecraft.data.Photo;
import java.util.function.IntUnaryOperator;

/** An image that is being edited, as 0xRRGGBB pixels. Every change gives a new one, so that it can be undone. */
public record Picture(int width, int height, int[] pixels) {
    /** Photos cannot be narrower or wider than this for their height. */
    static final double MIN_SHAPE = (double) Photo.WIDTH / Photo.HEIGHT;
    static final double MAX_SHAPE = (double) Photo.MAX_WIDTH / Photo.HEIGHT;

    /** A part of a picture, in its pixels. */
    public record Part(double x, double y, double width, double height) {}

    int at(int x, int y) {
        return pixels[y * width + x];
    }

    /** A quarter turn clockwise. */
    public Picture turned() {
        int[] turned = new int[pixels.length];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                turned[x * height + height - 1 - y] = at(x, y);
            }
        }
        return new Picture(height, width, turned);
    }

    /** Swaps left and right. */
    public Picture mirrored() {
        int[] mirrored = new int[pixels.length];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                mirrored[y * width + width - 1 - x] = at(x, y);
            }
        }
        return new Picture(width, height, mirrored);
    }

    public Picture recolored(IntUnaryOperator change) {
        int[] changed = new int[pixels.length];
        for (int i = 0; i < pixels.length; i++) {
            changed[i] = change.applyAsInt(pixels[i]);
        }
        return new Picture(width, height, changed);
    }

    /** What of this picture fits in a photo: all of it, unless it is too narrow or too wide. */
    public Part kept() {
        double shape = (double) width / height;
        double keptWidth = Math.min(width, height * MAX_SHAPE);
        double keptHeight = Math.min(height, width / MIN_SHAPE);
        return shape >= MIN_SHAPE && shape <= MAX_SHAPE ? new Part(0, 0, width, height)
                : new Part((width - keptWidth) / 2, (height - keptHeight) / 2, keptWidth, keptHeight);
    }

    /** Cuts out a part. A small one is enlarged, so that there is something to draw on. */
    public Picture cut(Part part) {
        int newHeight = Math.max(Photo.HEIGHT, (int) Math.round(part.height));
        return scaled(part, Math.max(1, (int) Math.round(part.width * newHeight / part.height)), newHeight);
    }

    /** Averages pixels where the result is smaller, and repeats them where it is larger. */
    Picture scaled(Part part, int newWidth, int newHeight) {
        int[] scaled = new int[newWidth * newHeight];
        for (int y = 0; y < newHeight; y++) {
            int top = Math.clamp((int) (part.y + y * part.height / newHeight), 0, height - 1);
            int bottom = Math.clamp((int) (part.y + (y + 1) * part.height / newHeight), top + 1, height);
            for (int x = 0; x < newWidth; x++) {
                int left = Math.clamp((int) (part.x + x * part.width / newWidth), 0, width - 1);
                int right = Math.clamp((int) (part.x + (x + 1) * part.width / newWidth), left + 1, width);
                scaled[y * newWidth + x] = average(left, top, right, bottom);
            }
        }
        return new Picture(newWidth, newHeight, scaled);
    }

    private int average(int left, int top, int right, int bottom) {
        int red = 0;
        int green = 0;
        int blue = 0;
        for (int y = top; y < bottom; y++) {
            for (int x = left; x < right; x++) {
                int pixel = at(x, y);
                red += pixel >> 16 & 0xFF;
                green += pixel >> 8 & 0xFF;
                blue += pixel & 0xFF;
            }
        }
        int area = (right - left) * (bottom - top);
        return red / area << 16 | green / area << 8 | blue / area;
    }

    /** A copy with a round brush drawn along a line. */
    public Picture withLine(double fromX, double fromY, double toX, double toY, double radius, int color) {
        int[] drawn = pixels.clone();
        double lineX = toX - fromX;
        double lineY = toY - fromY;
        double length = lineX * lineX + lineY * lineY;
        for (int y = Math.max(0, (int) (Math.min(fromY, toY) - radius)); y < Math.min(height, Math.max(fromY, toY) + radius + 1); y++) {
            for (int x = Math.max(0, (int) (Math.min(fromX, toX) - radius)); x < Math.min(width, Math.max(fromX, toX) + radius + 1); x++) {
                double along = length == 0 ? 0 : Math.clamp(((x + 0.5 - fromX) * lineX + (y + 0.5 - fromY) * lineY) / length, 0, 1);
                if (Math.hypot(x + 0.5 - fromX - along * lineX, y + 0.5 - fromY - along * lineY) <= radius) {
                    drawn[y * width + x] = color;
                }
            }
        }
        return new Picture(width, height, drawn);
    }

    /** The part that is kept, with as many of its pixels as a photo can have. */
    public Picture asPhoto() {
        Part kept = kept();
        int photoHeight = Math.clamp(Math.round(kept.height), Photo.HEIGHT, Photo.MAX_PIXELS_HIGH);
        return scaled(kept, Photo.pixelWidth(kept.width * photoHeight / kept.height, photoHeight), photoHeight);
    }
}
