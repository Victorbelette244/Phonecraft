package com.phonecraft.game;

import java.util.Arrays;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Collects the four-cornered faces of something solid, in the colors that they have in the sun. The corners of a face go
 * around it to the left, as seen from the outside.
 */
public final class Shape {
    /** Numbers per corner in {@link #data}: the place, then the place in the texture. */
    public static final int STRIDE = 5;
    private static final Vector3f SUN = new Vector3f(0.45F, 0.8F, 0.35F).normalize();
    private static final float SHADE = 0.58F;

    private float[] data = new float[4096];
    private int[] colors = new int[1024];
    private int corners;
    /** Where what comes next is put. */
    public final Matrix4f place = new Matrix4f();
    private final Vector3f[] placed = {new Vector3f(), new Vector3f(), new Vector3f(), new Vector3f()};
    private final Vector3f normal = new Vector3f();
    private final Vector3f along = new Vector3f();

    public void clear() {
        corners = 0;
        place.identity();
    }

    public int corners() {
        return corners;
    }

    public float[] data() {
        return data;
    }

    public int[] colors() {
        return colors;
    }

    /** Forgets the corners from this one on. */
    public void removeFrom(int corner) {
        corners = corner;
    }

    /** Adds a corner as it is. */
    public void corner(float x, float y, float z, float u, float v, int color) {
        if (corners == colors.length) {
            colors = Arrays.copyOf(colors, corners * 2);
            data = Arrays.copyOf(data, data.length * 2);
        }
        int at = corners * STRIDE;
        if (at + STRIDE > data.length) {
            data = Arrays.copyOf(data, data.length * 2);
        }
        data[at] = x;
        data[at + 1] = y;
        data[at + 2] = z;
        data[at + 3] = u;
        data[at + 4] = v;
        colors[corners++] = color;
    }

    /** Adds a face with the light of the sun on it. The corners are x, y and z, four times. */
    public void face(int color, float... at) {
        placeCorners(at);
        placed[1].sub(placed[0], normal);
        placed[2].sub(placed[0], along);
        normal.cross(along).normalize();
        add(scale(color, SHADE + (1 - SHADE) * Math.max(0, normal.dot(SUN))));
    }

    /** Adds a face that has its own light. */
    public void bright(int color, float... at) {
        placeCorners(at);
        add(color);
    }

    private void placeCorners(float[] at) {
        for (int i = 0; i < 4; i++) {
            place.transformPosition(at[i * 3], at[i * 3 + 1], at[i * 3 + 2], placed[i]);
        }
    }

    private void add(int color) {
        for (Vector3f corner : placed) {
            corner(corner.x, corner.y, corner.z, 0, 0, color);
        }
    }

    public void box(int color, float x0, float y0, float z0, float x1, float y1, float z1) {
        block(color, color, x0, y0, z0, x1, y1, z1, x0, z0, x1, z1);
    }

    /** A box whose top can have another color and be smaller than its bottom. It has no face below. */
    public void block(int side, int top, float x0, float y0, float z0, float x1, float y1, float z1,
            float topX0, float topZ0, float topX1, float topZ1) {
        face(top, topX0, y1, topZ1, topX1, y1, topZ1, topX1, y1, topZ0, topX0, y1, topZ0);
        face(side, x0, y0, z1, x1, y0, z1, topX1, y1, topZ1, topX0, y1, topZ1);
        face(side, x1, y0, z0, x0, y0, z0, topX0, y1, topZ0, topX1, y1, topZ0);
        face(side, x1, y0, z1, x1, y0, z0, topX1, y1, topZ0, topX1, y1, topZ1);
        face(side, x0, y0, z0, x0, y0, z1, topX0, y1, topZ1, topX0, y1, topZ0);
    }

    /** A box of light. */
    public void glow(int color, float x0, float y0, float z0, float x1, float y1, float z1) {
        bright(color, x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0);
        bright(color, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1);
        bright(color, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0);
        bright(color, x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1);
        bright(color, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0);
    }

    /** A flat piece of ground, seen from above. */
    public void ground(int color, float x0, float z0, float x1, float z1, float y) {
        face(color, x0, y, z1, x1, y, z1, x1, y, z0, x0, y, z0);
    }

    /** An upright column with a number of sides, which can be wider at one end, and a lid if it does not end in a point. */
    public void column(int color, int sides, float x, float z, float y0, float radius0, float y1, float radius1) {
        for (int i = 0; i < sides; i++) {
            double from = Math.PI * 2 * i / sides;
            double to = Math.PI * 2 * (i + 1) / sides;
            float x0 = (float) Math.sin(from);
            float z0 = (float) Math.cos(from);
            float x1 = (float) Math.sin(to);
            float z1 = (float) Math.cos(to);
            face(color, x + x0 * radius0, y0, z + z0 * radius0, x + x1 * radius0, y0, z + z1 * radius0,
                    x + x1 * radius1, y1, z + z1 * radius1, x + x0 * radius1, y1, z + z0 * radius1);
            if (radius1 > 0.01F) {
                face(color, x + x0 * radius1, y1, z + z0 * radius1, x + x1 * radius1, y1, z + z1 * radius1, x, y1, z, x, y1, z);
            }
        }
    }

    /** Something round, made of columns. */
    public void ball(int color, int sides, float x, float y, float z, float radius) {
        float[] heights = {-1, -0.7F, 0, 0.7F, 1};
        for (int i = 0; i < 4; i++) {
            column(color, sides, x, z, y + heights[i] * radius, radius * (float) Math.sqrt(1 - heights[i] * heights[i]),
                    y + heights[i + 1] * radius, radius * (float) Math.sqrt(1 - heights[i + 1] * heights[i + 1]));
        }
    }

    /** Makes a color darker or, up to white, brighter. */
    public static int scale(int color, float light) {
        return color & 0xFF000000 | channel((color >> 16 & 0xFF) * light) << 16 | channel((color >> 8 & 0xFF) * light) << 8 | channel((color & 0xFF) * light);
    }

    public static int mix(int a, int b, float share) {
        int color = 0;
        for (int shift = 0; shift < 32; shift += 8) {
            color |= channel((a >>> shift & 0xFF) * (1 - share) + (b >>> shift & 0xFF) * share) << shift;
        }
        return color;
    }

    private static int channel(float value) {
        return Math.clamp((int) value, 0, 255);
    }
}
