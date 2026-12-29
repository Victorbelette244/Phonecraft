package com.phonecraft.client.map;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;

/**
 * A pixel picture with a thickness, like items in the hand. It lies flat around the origin, one pixel is one unit, and
 * the first row of the picture is at the front, toward -z. Each character but a dot stands for one of the colors.
 */
final class PixelSolid {
    /** The corners are x, y and z of four points. The color is an index, or that of the edge. */
    private record Face(float[] corners, int color) {}

    private final List<Face> faces = new ArrayList<>();
    private final String kinds;

    PixelSolid(float thickness, String kinds, String... rows) {
        this.kinds = kinds;
        int width = rows[0].length();
        float top = thickness / 2;
        for (int row = 0; row < rows.length; row++) {
            for (int column = 0; column < width; column++) {
                int color = colorAt(rows, column, row);
                if (color < 0) {
                    continue;
                }
                float west = column - width / 2f;
                float east = west + 1;
                float north = row - rows.length / 2f;
                float south = north + 1;
                faces.add(new Face(new float[] {west, top, north, west, top, south, east, top, south, east, top, north}, color));
                faces.add(new Face(new float[] {west, -top, south, west, -top, north, east, -top, north, east, -top, south}, color));
                int edge = kinds.length();
                if (colorAt(rows, column - 1, row) < 0) {
                    faces.add(new Face(new float[] {west, top, north, west, -top, north, west, -top, south, west, top, south}, edge));
                }
                if (colorAt(rows, column + 1, row) < 0) {
                    faces.add(new Face(new float[] {east, top, south, east, -top, south, east, -top, north, east, top, north}, edge));
                }
                if (colorAt(rows, column, row - 1) < 0) {
                    faces.add(new Face(new float[] {east, top, north, east, -top, north, west, -top, north, west, top, north}, edge));
                }
                if (colorAt(rows, column, row + 1) < 0) {
                    faces.add(new Face(new float[] {west, top, south, west, -top, south, east, -top, south, east, top, south}, edge));
                }
            }
        }
    }

    private int colorAt(String[] rows, int column, int row) {
        return row < 0 || row >= rows.length || column < 0 || column >= rows[row].length() ? -1 : kinds.indexOf(rows[row].charAt(column));
    }

    /**
     * Takes a color for each kind of pixel, and then that of the edge. It glows, so it can be seen at night, and only
     * the colors tell its sides apart.
     */
    void draw(PoseStack poses, VertexConsumer out, int... colors) {
        PoseStack.Pose pose = poses.last();
        for (Face face : faces) {
            for (int i = 0; i < face.corners.length; i += 3) {
                out.addVertex(pose, face.corners[i], face.corners[i + 1], face.corners[i + 2]).setColor(colors[face.color]).setUv(0.5f, 0.5f)
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT)
                        .setNormal(0, 1, 0); // As if all of it faced up, or the game would make the sides much darker.
            }
        }
    }
}
