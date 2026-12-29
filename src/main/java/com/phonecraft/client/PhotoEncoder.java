package com.phonecraft.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.phonecraft.data.Jpeg;
import com.phonecraft.data.Photo;

/** Turns part of a screenshot into a photo. */
public final class PhotoEncoder {
    private PhotoEncoder() {}

    /** Takes the whole image, or the middle of one that is narrower or wider than a photo can be. */
    public static byte[] encode(NativeImage image) {
        double shape = Math.clamp((double) image.getWidth() / image.getHeight(), (double) Photo.WIDTH / Photo.HEIGHT, (double) Photo.MAX_WIDTH / Photo.HEIGHT);
        double height = Math.min(image.getHeight(), image.getWidth() / shape);
        double width = height * shape;
        int pixelsHigh = pixelsHigh(height);
        int pixelsWide = Photo.pixelWidth(width * pixelsHigh / height, pixelsHigh);
        return encode(shrink(image, (image.getWidth() - width) / 2, (image.getHeight() - height) / 2, width, height, pixelsWide, pixelsHigh), pixelsWide, pixelsHigh);
    }

    /** Takes 0xRRGGBB pixels that already have a size that a photo can have. */
    public static byte[] encode(int[] pixels, int width, int height) {
        return Jpeg.encode(pixels, width, height, Photo.MAX_BYTES);
    }

    /** As many as there are to begin with, if a photo can have that many. */
    static int pixelsHigh(double height) {
        return Math.clamp(Math.round(height), Photo.HEIGHT, Photo.MAX_PIXELS_HIGH);
    }

    /** Averages what each new pixel covers of the area, also when it covers pixels only in part. Gives 0xRRGGBB pixels. */
    static int[] shrink(NativeImage image, double left, double top, double width, double height, int newWidth, int newHeight) {
        int[] from = image.getPixelsRGBA();
        int stride = image.getWidth();
        int[] pixels = new int[newWidth * newHeight];
        for (int y = 0; y < newHeight; y++) {
            double upper = top + y * height / newHeight;
            double lower = top + (y + 1) * height / newHeight;
            int firstRow = Math.clamp((int) upper, 0, image.getHeight() - 1);
            int lastRow = Math.clamp((int) Math.ceil(lower) - 1, firstRow, image.getHeight() - 1);
            for (int x = 0; x < newWidth; x++) {
                double start = left + x * width / newWidth;
                double end = left + (x + 1) * width / newWidth;
                int first = Math.clamp((int) start, 0, stride - 1);
                int last = Math.clamp((int) Math.ceil(end) - 1, first, stride - 1);
                double red = 0;
                double green = 0;
                double blue = 0;
                double covered = 0;
                for (int row = firstRow; row <= lastRow; row++) {
                    double part = Math.max(1e-6, Math.min(row + 1, lower) - Math.max(row, upper));
                    for (int column = first; column <= last; column++) {
                        double weight = part * Math.max(1e-6, Math.min(column + 1, end) - Math.max(column, start));
                        int abgr = from[row * stride + column];
                        red += weight * (abgr & 0xFF);
                        green += weight * (abgr >> 8 & 0xFF);
                        blue += weight * (abgr >> 16 & 0xFF);
                        covered += weight;
                    }
                }
                pixels[y * newWidth + x] = (int) (red / covered + 0.5) << 16 | (int) (green / covered + 0.5) << 8 | (int) (blue / covered + 0.5);
            }
        }
        return pixels;
    }
}
