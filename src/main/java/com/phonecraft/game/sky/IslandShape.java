package com.phonecraft.game.sky;

import com.phonecraft.game.Shape;
import java.util.List;

/** Turns a cube of the islands into faces: how they look by day, and the light that lanterns add in the dark. */
public final class IslandShape {
    public static final int CUBE = 16;
    /** Pictures in a row of the texture. */
    public static final int TILES = 8;
    private static final int GLOW_REACH = 8;
    private static final int GLOW = 0xFFFFC27A;
    /** For each side: its direction, then its four corners. */
    private static final int[][] SIDES = {
            {0, 1, 0, 0, 1, 1, 1, 1, 1, 1, 1, 0, 0, 1, 0},
            {0, -1, 0, 0, 0, 0, 1, 0, 0, 1, 0, 1, 0, 0, 1},
            {0, 0, 1, 0, 0, 1, 1, 0, 1, 1, 1, 1, 0, 1, 1},
            {0, 0, -1, 1, 0, 0, 0, 0, 0, 0, 1, 0, 1, 1, 0},
            {1, 0, 0, 1, 0, 1, 1, 0, 0, 1, 1, 0, 1, 1, 1},
            {-1, 0, 0, 0, 0, 0, 0, 0, 1, 0, 1, 1, 0, 1, 0}};
    private static final float[] LIGHT = {1, 0.5F, 0.84F, 0.68F, 0.76F, 0.62F};
    /** The darkness of a corner with this many blocks around it. */
    private static final float[] CORNER = {1, 0.82F, 0.68F, 0.56F};

    /** The middle of something that glows. */
    public record Glow(float x, float y, float z) {}

    private IslandShape() {}

    public static void build(Islands world, int cubeX, int cubeY, int cubeZ, List<Glow> glows, Shape day, Shape night) {
        day.clear();
        night.clear();
        float middle = CUBE / 2F;
        List<Glow> near = glows.stream().filter(glow -> Math.abs(glow.x - cubeX * CUBE - middle) < middle + GLOW_REACH
                && Math.abs(glow.y - cubeY * CUBE - middle) < middle + GLOW_REACH && Math.abs(glow.z - cubeZ * CUBE - middle) < middle + GLOW_REACH).toList();
        for (int y = cubeY * CUBE; y < (cubeY + 1) * CUBE; y++) {
            for (int z = cubeZ * CUBE; z < (cubeZ + 1) * CUBE; z++) {
                for (int x = cubeX * CUBE; x < (cubeX + 1) * CUBE; x++) {
                    Block block = world.get(x, y, z);
                    if (block == Block.AIR) {
                        continue;
                    }
                    for (int side = 0; side < SIDES.length; side++) {
                        int[] at = SIDES[side];
                        Block next = world.get(x + at[0], y + at[1], z + at[2]);
                        if (!next.isOpaque() && !(next == block && block == Block.PANE)) {
                            face(world, x, y, z, block, side, near, day, night);
                        }
                    }
                }
            }
        }
    }

    private static void face(Islands world, int x, int y, int z, Block block, int side, List<Glow> glows, Shape day, Shape night) {
        int[] at = SIDES[side];
        int tile = side == 0 ? block.top : side == 1 ? block.bottom : block.side;
        for (int corner = 0; corner < 4; corner++) {
            int cx = at[3 + corner * 3];
            int cy = at[4 + corner * 3];
            int cz = at[5 + corner * 3];
            float u = (tile % TILES + (corner == 1 || corner == 2 ? 0.999F : 0.001F)) / TILES;
            float v = (tile / TILES + (corner < 2 ? 0.999F : 0.001F)) / TILES;
            float light = block.glows() ? 1 : LIGHT[side] * CORNER[around(world, x, y, z, at, cx, cy, cz)];
            day.corner(x + cx, y + cy, z + cz, u, v, Shape.scale(0xFFFFFFFF, light));
            float glow = block.glows() ? 1 : glow(glows, x + cx, y + cy, z + cz, at);
            night.corner(x + cx, y + cy, z + cz, u, v, Shape.scale(block.glows() ? 0xFFFFFFFF : GLOW, glow));
        }
        int first = night.corners() - 4;
        boolean dark = true;
        for (int i = first; i < night.corners(); i++) {
            dark &= (night.colors()[i] & 0xFFFFFF) == 0;
        }
        if (dark) {
            night.removeFrom(first);
        }
    }

    /** How many blocks darken this corner of a face. */
    private static int around(Islands world, int x, int y, int z, int[] side, int cx, int cy, int cz) {
        int dx = side[0] != 0 ? side[0] : cx * 2 - 1;
        int dy = side[1] != 0 ? side[1] : cy * 2 - 1;
        int dz = side[2] != 0 ? side[2] : cz * 2 - 1;
        int count = world.get(x + dx, y + dy, z + dz).isOpaque() ? 1 : 0;
        if (side[0] == 0) {
            count += world.get(x, y + dy, z + dz).isOpaque() ? 1 : 0;
        }
        if (side[1] == 0) {
            count += world.get(x + dx, y, z + dz).isOpaque() ? 1 : 0;
        }
        if (side[2] == 0) {
            count += world.get(x + dx, y + dy, z).isOpaque() ? 1 : 0;
        }
        return count;
    }

    private static float glow(List<Glow> glows, float x, float y, float z, int[] side) {
        float sum = 0;
        for (Glow glow : glows) {
            float dx = glow.x - x;
            float dy = glow.y - y;
            float dz = glow.z - z;
            float distance = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (distance < GLOW_REACH && dx * side[0] + dy * side[1] + dz * side[2] > -0.6F) {
                float left = 1 - distance / GLOW_REACH;
                sum += left * left;
            }
        }
        return Math.min(1, sum);
    }
}
