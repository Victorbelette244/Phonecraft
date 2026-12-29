package com.phonecraft.client;

/** A rectangle that can be drawn and clicked. */
public record Area(int x, int y, int width, int height) {
    public boolean contains(double pointX, double pointY) {
        return pointX >= x && pointX < x + width && pointY >= y && pointY < y + height;
    }
}
