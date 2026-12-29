package com.phonecraft.laptop;

/**
 * Where a window of a laptop is on the desktop, with its frame, and how that changes when it is moved, resized or put
 * against an edge. A window always stays on the desktop as a whole.
 */
public final class WindowBox {
    /** The frame: the bar with the title at the top, and the line around the rest. */
    public static final int TITLE = 13;
    public static final int BORDER = 1;
    /** Apps count on at least the room that they have on a phone held upright: 122 by 180. */
    public static final int MIN_WIDTH = 122 + 2 * BORDER;
    public static final int MIN_HEIGHT = 180 + TITLE + BORDER;
    /** How close to an edge the mouse has to be to put a window against it. */
    private static final int SNAP = 3;

    /** What part of the desktop a window fills by itself. */
    public enum Snap { NONE, FULL, LEFT, RIGHT }

    private int deskWidth;
    private int deskHeight;
    private int x;
    private int y;
    private int width;
    private int height;
    private Snap snap = Snap.NONE;
    /** Where it was before it was put against an edge. */
    private int[] free;

    public WindowBox(int deskWidth, int deskHeight, int x, int y, int width, int height) {
        this.deskWidth = deskWidth;
        this.deskHeight = deskHeight;
        place(x, y, width, height);
    }

    public int x() {
        return x;
    }

    public int y() {
        return y;
    }

    public int width() {
        return width;
    }

    public int height() {
        return height;
    }

    public Snap snapped() {
        return snap;
    }

    public int contentX() {
        return x + BORDER;
    }

    public int contentY() {
        return y + TITLE;
    }

    public int contentWidth() {
        return width - 2 * BORDER;
    }

    public int contentHeight() {
        return height - TITLE - BORDER;
    }

    public boolean contains(double pointX, double pointY) {
        return pointX >= x && pointX < x + width && pointY >= y && pointY < y + height;
    }

    private void place(int newX, int newY, int newWidth, int newHeight) {
        width = Math.clamp(newWidth, MIN_WIDTH, deskWidth);
        height = Math.clamp(newHeight, MIN_HEIGHT, deskHeight);
        x = Math.clamp(newX, 0, deskWidth - width);
        y = Math.clamp(newY, 0, deskHeight - height);
    }

    /** Keeps the window on a desktop that has become smaller or larger. */
    public void resizeDesk(int newDeskWidth, int newDeskHeight) {
        deskWidth = newDeskWidth;
        deskHeight = newDeskHeight;
        if (snap == Snap.NONE) {
            place(x, y, width, height);
        } else {
            snap(snap);
        }
    }

    /** Moves the top left corner. */
    public void moveTo(double newX, double newY) {
        place((int) Math.round(newX), (int) Math.round(newY), width, height);
    }

    /** Moves the left or right edge (-1 or 1, or 0 for neither), and the top or bottom one, to the mouse. The others stay. */
    public void resizeTo(int sideX, int sideY, double mouseX, double mouseY) {
        int right = x + width;
        int bottom = y + height;
        int newX = sideX < 0 ? Math.clamp(Math.round(mouseX), 0, right - MIN_WIDTH) : x;
        int newY = sideY < 0 ? Math.clamp(Math.round(mouseY), 0, bottom - MIN_HEIGHT) : y;
        int newRight = sideX > 0 ? Math.clamp(Math.round(mouseX), x + MIN_WIDTH, deskWidth) : right;
        int newBottom = sideY > 0 ? Math.clamp(Math.round(mouseY), y + MIN_HEIGHT, deskHeight) : bottom;
        snap = Snap.NONE;
        place(newX, newY, newRight - newX, newBottom - newY);
    }

    /** Which part of the desktop a window gets when it is let go with the mouse here. */
    public static Snap snapAt(double mouseX, double mouseY, int deskWidth) {
        return mouseY < SNAP ? Snap.FULL : mouseX < SNAP ? Snap.LEFT : mouseX >= deskWidth - SNAP ? Snap.RIGHT : Snap.NONE;
    }

    /** Fills a part of the desktop, or goes back to where it was. */
    public void snap(Snap to) {
        if (snap == Snap.NONE && to != Snap.NONE) {
            free = new int[] {x, y, width, height};
        }
        snap = to;
        switch (to) {
            case FULL -> place(0, 0, deskWidth, deskHeight);
            case LEFT -> place(0, 0, deskWidth / 2, deskHeight);
            case RIGHT -> place(deskWidth - deskWidth / 2, 0, deskWidth / 2, deskHeight);
            case NONE -> {
                if (free != null) {
                    place(free[0], free[1], free[2], free[3]);
                }
            }
        }
    }

    /** Takes a window off the edge when it is dragged away. The mouse stays at the same part of the title bar. */
    public void tearOff(double mouseX, double mouseY) {
        double part = (mouseX - x) / width;
        double down = mouseY - y;
        snap(Snap.NONE);
        moveTo(mouseX - part * width, mouseY - down);
    }

    /** The edges that the mouse is on: -1 for left or top, 1 for right or bottom, 0 for neither. */
    public int[] edgesAt(double mouseX, double mouseY) {
        if (snap == Snap.FULL || mouseX < x - 2 || mouseX >= x + width + 2 || mouseY < y - 2 || mouseY >= y + height + 2) {
            return new int[] {0, 0};
        }
        boolean onSide = mouseX < x + BORDER || mouseX >= x + width - BORDER;
        boolean onEnd = mouseY < y + BORDER || mouseY >= y + height - BORDER;
        // Near a corner, both of its edges move.
        int corner = 6;
        int sideX = mouseX < x + (onEnd ? corner : BORDER) ? -1 : mouseX >= x + width - (onEnd ? corner : BORDER) ? 1 : 0;
        int sideY = mouseY < y + (onSide ? corner : BORDER) ? -1 : mouseY >= y + height - (onSide ? corner : BORDER) ? 1 : 0;
        return new int[] {sideX, sideY};
    }
}
