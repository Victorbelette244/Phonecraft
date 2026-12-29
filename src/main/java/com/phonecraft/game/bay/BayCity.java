package com.phonecraft.game.bay;

import com.phonecraft.game.Shape;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * The city of Volt Bay, the same for everyone: a grid of streets on an island, with a beach and a pier in the south. A unit is a
 * meter, x goes east and z goes south. Streets and the blocks between them are counted from the north west.
 */
public final class BayCity {
    public static final int BLOCKS = 8;
    public static final int PITCH = 44;
    public static final int ROAD = 12;
    public static final int SIZE = BLOCKS * PITCH + ROAD;
    /** How far from its middle one drives on a road. */
    public static final float LANE = 2.9F;
    /** The part of a block around its lots. */
    public static final float WALK = 3;
    public static final int CELLS = 30;
    static final float SHORE = SIZE + 34;
    static final float PIER_END = SHORE + 60;
    static final float PIER_X = 182;
    private static final float PIER_HALF = 6;
    private static final float EDGE = 9;
    private static final int BUCKETS = BLOCKS + 4;

    /** Something solid that stands on the ground. */
    public record Solid(float x0, float z0, float x1, float z1, float height) {}

    public record Spot(float x, float z) {}

    private enum Kind { TOWER, SHOPS, HOUSES, PARK, HARBOR, PLAZA, GARAGE, HOTEL }

    private static final int[] WALLS = {0xFFF6D7B8, 0xFFF2A48E, 0xFF9ED8CF, 0xFFCDB8E8, 0xFFF7E6A6, 0xFFE8EDF2, 0xFFE98B9B, 0xFFA9C7EE};
    private static final int[] GLASS_WALLS = {0xFF5B7FB8, 0xFF4F9AA8, 0xFF7A6CB4, 0xFF4E6489, 0xFF8A7F9E};
    private static final int[] SIGNS = {0xFFFF5FA8, 0xFF3FE6F0, 0xFFFFE14D, 0xFF8CFF6B, 0xFFB98CFF};
    private static final int[] LIT = {0xFFFFD98A, 0xFFFFEFC0, 0xFFFFC070, 0xFFBFE4FF};
    private static final int[] LEAVES = {0xFF5FBF7A, 0xFF4BA873, 0xFF8CCB6A};
    private static final int WINDOW = 0xFF3A4E72;
    private static final int ASPHALT = 0xFF565B70;
    private static final int LINE = 0xFFF0E8D0;
    private static final int PAVEMENT = 0xFFC9C6D0;
    private static final int GRASS = 0xFF86C77A;
    private static final int SAND = 0xFFF5DFAE;

    private final List<Solid> solids = new ArrayList<>();
    private final List<List<Solid>> buckets = new ArrayList<>();
    public final List<Spot> cells = new ArrayList<>();
    /** The city as seen by day, and what shines in the dark. */
    public final Shape day = new Shape();
    public final Shape night = new Shape();
    private final Random random = new Random(2024);

    public BayCity() {
        for (int i = 0; i < BUCKETS * BUCKETS; i++) {
            buckets.add(new ArrayList<>());
        }
        land();
        for (int i = 0; i < BLOCKS; i++) {
            for (int j = 0; j < BLOCKS; j++) {
                block(i, j);
            }
        }
        beach();
        scatterCells();
    }

    /** The middle of a street. */
    public static float road(int index) {
        return index * PITCH + ROAD / 2F;
    }

    private static Kind kind(int i, int j) {
        if (i == 2 && j == 6) {
            return Kind.GARAGE;
        }
        if (i == 4 && j == 3) {
            return Kind.PLAZA;
        }
        if (i >= 3 && i <= 5 && j >= 2 && j <= 4) {
            return Kind.TOWER;
        }
        if (j == 5 && (i == 3 || i == 4) || i == 1 && j == 2) {
            return Kind.PARK;
        }
        if (j == 0 && i < 3) {
            return Kind.HARBOR;
        }
        if (j == 7) {
            return Kind.HOTEL;
        }
        return i >= 6 && j >= 1 || i <= 1 && j >= 4 ? Kind.HOUSES : Kind.SHOPS;
    }

    /** What the ground there looks like from high above. */
    public static int mapColor(float x, float z) {
        if (x < -EDGE || z < -EDGE || x > SIZE + EDGE || z > SHORE) {
            return Math.abs(x - PIER_X) < PIER_HALF && z > 0 && z < PIER_END ? 0xFFD9A77F : 0xFF3E9CC9;
        }
        if (z > SIZE) {
            return SAND;
        }
        if (isRoad(x) || isRoad(z)) {
            return x < 0 || z < 0 || x > SIZE ? PAVEMENT : 0xFF6E748C;
        }
        return switch (kind((int) x / PITCH, (int) z / PITCH)) {
            case PARK -> GRASS;
            case HOUSES -> 0xFFB5D6A0;
            case TOWER, PLAZA -> 0xFFA9B6D6;
            case HARBOR -> 0xFFB9B2A8;
            case GARAGE -> 0xFFFFB86B;
            default -> 0xFFE3CFC2;
        };
    }

    private static boolean isRoad(float at) {
        return at < 0 || Math.floorMod((int) at, PITCH) < ROAD;
    }

    // Finding the way

    private static int bucket(float at) {
        return Math.clamp((int) Math.floor(at / PITCH) + 1, 0, BUCKETS - 1);
    }

    private void solid(float x0, float z0, float x1, float z1, float height) {
        Solid solid = new Solid(x0, z0, x1, z1, height);
        solids.add(solid);
        for (int i = bucket(x0 - 3); i <= bucket(x1 + 3); i++) {
            for (int j = bucket(z0 - 3); j <= bucket(z1 + 3); j++) {
                buckets.get(j * BUCKETS + i).add(solid);
            }
        }
    }

    public List<Solid> solids() {
        return solids;
    }

    /** How a circle has to move to be out of everything solid, or null if it is free. */
    public Spot pushOut(float x, float z, float radius) {
        float startX = x;
        float startZ = z;
        for (Solid solid : buckets.get(bucket(z) * BUCKETS + bucket(x))) {
            float nearX = Math.clamp(x, solid.x0, solid.x1);
            float nearZ = Math.clamp(z, solid.z0, solid.z1);
            float dx = x - nearX;
            float dz = z - nearZ;
            float distance = (float) Math.hypot(dx, dz);
            if (distance >= radius) {
                continue;
            }
            if (distance > 0.001F) {
                x = nearX + dx / distance * radius;
                z = nearZ + dz / distance * radius;
            } else { // Its middle is inside: out by the nearest side.
                float west = x - solid.x0;
                float east = solid.x1 - x;
                float north = z - solid.z0;
                float south = solid.z1 - z;
                float least = Math.min(Math.min(west, east), Math.min(north, south));
                if (least == west) {
                    x = solid.x0 - radius;
                } else if (least == east) {
                    x = solid.x1 + radius;
                } else if (least == north) {
                    z = solid.z0 - radius;
                } else {
                    z = solid.z1 + radius;
                }
            }
        }
        boolean onPier = z > SHORE - 6 && Math.abs(startX - PIER_X) < PIER_HALF + 1;
        if (onPier) {
            z = Math.min(z, PIER_END - 1 - radius);
            if (z > SHORE - radius - 2) {
                x = Math.clamp(x, PIER_X - PIER_HALF + radius, PIER_X + PIER_HALF - radius);
            }
        } else {
            z = Math.min(z, SHORE - 2 - radius);
        }
        x = Math.clamp(x, -EDGE + 1 + radius, SIZE + EDGE - 1 - radius);
        z = Math.max(z, -EDGE + 1 + radius);
        return x == startX && z == startZ ? null : new Spot(x - startX, z - startZ);
    }

    /** Whether something is in the way at this place and height. */
    public boolean isInside(float x, float y, float z) {
        for (Solid solid : buckets.get(bucket(z) * BUCKETS + bucket(x))) {
            if (y < solid.height && x > solid.x0 && x < solid.x1 && z > solid.z0 && z < solid.z1) {
                return true;
            }
        }
        return false;
    }

    /** Whether nothing stands between two places. */
    public boolean isClear(float x0, float z0, float x1, float z1) {
        int steps = 1 + (int) (Math.hypot(x1 - x0, z1 - z0) / 2);
        for (int i = 0; i <= steps; i++) {
            float share = (float) i / steps;
            if (isInside(x0 + (x1 - x0) * share, 1, z0 + (z1 - z0) * share)) {
                return false;
            }
        }
        return true;
    }

    // Building it

    private int pick(int[] from) {
        return from[random.nextInt(from.length)];
    }

    private void land() {
        day.ground(0xFF3E9CC9, -900, -900, 900 + SIZE, 900 + SIZE, -2.2F);
        day.block(0xFF8D8798, PAVEMENT, -EDGE, -2.2F, -EDGE, SIZE + EDGE, -0.06F, SIZE + 1, -EDGE, -EDGE, SIZE + EDGE, SIZE + 1);
        for (int i = 0; i <= BLOCKS; i++) {
            float at = i * PITCH;
            day.ground(ASPHALT, at, 0, at + ROAD, SIZE, 0);
            for (int j = 0; j < BLOCKS; j++) {
                float from = j * PITCH + ROAD;
                day.ground(ASPHALT, from, at, from + PITCH - ROAD, at + ROAD, 0);
                for (float dash = 4; dash < PITCH - ROAD - 4; dash += 5) {
                    day.ground(LINE, at + ROAD / 2F - 0.12F, from + dash, at + ROAD / 2F + 0.12F, from + dash + 2.4F, 0.05F);
                    day.ground(LINE, from + dash, at + ROAD / 2F - 0.12F, from + dash + 2.4F, at + ROAD / 2F + 0.12F, 0.05F);
                }
                for (int stripe = 0; stripe < 6; stripe++) {
                    float side = at + 1.1F + stripe * 1.8F;
                    day.ground(LINE, side, from + 0.6F, side + 0.9F, from + 2.6F, 0.05F);
                    day.ground(LINE, side, from + PITCH - ROAD - 2.6F, side + 0.9F, from + PITCH - ROAD - 0.6F, 0.05F);
                    day.ground(LINE, from + 0.6F, side, from + 2.6F, side + 0.9F, 0.05F);
                    day.ground(LINE, from + PITCH - ROAD - 2.6F, side, from + PITCH - ROAD - 0.6F, side + 0.9F, 0.05F);
                }
            }
        }
        // Hills on the other side of the water.
        for (int i = 0; i < 26; i++) {
            float x = -500 + i * 55 + random.nextFloat() * 30;
            float radius = 60 + random.nextFloat() * 70;
            day.column(Shape.mix(0xFF6FA8B8, 0xFF9CCBD8, random.nextFloat()), 7, x, -480 - random.nextFloat() * 120, -2, radius, 25 + random.nextFloat() * 70, radius * 0.15F);
        }
    }

    private void block(int i, int j) {
        float x = i * PITCH + ROAD;
        float z = j * PITCH + ROAD;
        float end = PITCH - ROAD;
        Kind kind = kind(i, j);
        int ground = kind == Kind.PARK || kind == Kind.HOUSES ? GRASS : kind == Kind.HARBOR ? 0xFFA8A39C : 0xFFD8D3D8;
        day.block(0xFFA9A5B3, PAVEMENT, x, -0.06F, z, x + end, 0.18F, z + end, x, z, x + end, z + end);
        day.ground(ground, x + WALK, z + WALK, x + end - WALK, z + end - WALK, 0.22F);
        for (int corner = 0; corner < 4; corner++) {
            lamp(x + (corner % 2 == 0 ? 1.2F : end - 1.2F), z + (corner < 2 ? 1.2F : end - 1.2F), corner % 2 == 0 ? -1 : 1);
        }
        x += WALK;
        z += WALK;
        float size = end - 2 * WALK;
        switch (kind) {
            case TOWER -> tower(x + 2, z + 2, size - 4);
            case SHOPS -> {
                float half = size / 2;
                for (int part = 0; part < 4; part++) {
                    float px = x + part % 2 * half;
                    float pz = z + part / 2 * half;
                    float height = 7 + random.nextInt(5) * 3.4F;
                    house(px + 0.4F, pz + 0.4F, px + half - 0.4F, pz + half - 0.4F, height, pick(WALLS), true);
                }
            }
            case HOTEL -> {
                house(x + 2, z + 2, x + size - 2, z + 13, 17 + random.nextInt(4) * 3.4F, pick(WALLS), true);
                day.ground(0xFF6FD3E8, x + 5, z + 17, x + size - 5, z + 23, 0.28F);
                palm(x + 2, z + 22);
                palm(x + size - 2, z + 16);
            }
            case HOUSES -> {
                for (int part = 0; part < 4; part++) {
                    cottage(x + 2 + part % 2 * 13, z + 2 + part / 2 * 13);
                }
            }
            case PARK -> park(x, z, size);
            case HARBOR -> harbor(x, z, size);
            case PLAZA -> plaza(x + size / 2, z + size / 2);
            case GARAGE -> garage(x, z, size);
        }
    }

    private void lamp(float x, float z, int side) {
        day.column(0xFF4B5266, 5, x, z, 0.18F, 0.12F, 5.4F, 0.08F);
        day.box(0xFF4B5266, Math.min(x, x + side * 1.8F), 5.3F, z - 0.08F, Math.max(x, x + side * 1.8F), 5.45F, z + 0.08F);
        float head = x + side * 1.8F;
        day.glow(0xFFFFF6DC, head - 0.35F, 5.1F, z - 0.2F, head + 0.35F, 5.3F, z + 0.2F);
        night.glow(0xFFFFE6A8, head - 0.4F, 5.05F, z - 0.25F, head + 0.4F, 5.35F, z + 0.25F);
        pool(head, z, 7, 0xFFFFC878);
    }

    /** Light on the ground, which gets weaker to its edge. */
    private void pool(float x, float z, float radius, int color) {
        int edge = color & 0xFFFFFF;
        int middle = color & 0xFFFFFF | 0x78000000;
        for (int i = 0; i < 10; i++) {
            double from = Math.PI * 2 * i / 10;
            double to = Math.PI * 2 * (i + 1) / 10;
            night.corner(x, 0.3F, z, 0, 0, middle);
            night.corner(x + (float) Math.sin(from) * radius, 0.3F, z + (float) Math.cos(from) * radius, 0, 0, edge);
            night.corner(x + (float) Math.sin(to) * radius, 0.3F, z + (float) Math.cos(to) * radius, 0, 0, edge);
            night.corner(x, 0.3F, z, 0, 0, middle);
        }
    }

    /** A rectangle on a wall. The wall is one of four, and the rest is measured along it and up. */
    private static void onWall(Shape shape, int color, boolean lit, float x0, float z0, float x1, float z1, int wall, float from, float to, float low, float high, float out) {
        float[] at = switch (wall) {
            case 0 -> new float[] {x0 + from, low, z1 + out, x0 + to, low, z1 + out, x0 + to, high, z1 + out, x0 + from, high, z1 + out};
            case 1 -> new float[] {x1 - from, low, z0 - out, x1 - to, low, z0 - out, x1 - to, high, z0 - out, x1 - from, high, z0 - out};
            case 2 -> new float[] {x1 + out, low, z1 - from, x1 + out, low, z1 - to, x1 + out, high, z1 - to, x1 + out, high, z1 - from};
            default -> new float[] {x0 - out, low, z0 + from, x0 - out, low, z0 + to, x0 - out, high, z0 + to, x0 - out, high, z0 + from};
        };
        if (lit) {
            shape.bright(color, at);
        } else {
            shape.face(color, at);
        }
    }

    private void windows(float x0, float z0, float x1, float z1, float low, float high, float share) {
        for (int wall = 0; wall < 4; wall++) {
            float length = wall < 2 ? x1 - x0 : z1 - z0;
            int count = (int) ((length - 1) / 2.8F);
            float gap = length / count;
            for (float y = low; y + 2.4F < high; y += 3.4F) {
                for (int i = 0; i < count; i++) {
                    float from = i * gap + gap * 0.2F;
                    float to = (i + 1) * gap - gap * 0.2F;
                    onWall(day, random.nextInt(5) == 0 ? 0xFF5F7DA8 : WINDOW, false, x0, z0, x1, z1, wall, from, to, y, y + 1.9F, 0.06F);
                    if (random.nextFloat() < share) {
                        onWall(night, Shape.scale(pick(LIT), 0.6F + random.nextFloat() * 0.4F), true, x0, z0, x1, z1, wall, from, to, y, y + 1.9F, 0.1F);
                    }
                }
            }
        }
    }

    private void house(float x0, float z0, float x1, float z1, float height, int color, boolean shops) {
        solid(x0, z0, x1, z1, height);
        day.box(color, x0, 0.2F, z0, x1, height, z1);
        day.box(Shape.scale(color, 0.85F), x0 - 0.2F, height - 0.1F, z0 - 0.2F, x1 + 0.2F, height + 0.5F, z1 + 0.2F);
        day.box(0xFFB7B3C2, x0 + 2, height + 0.5F, z0 + 2, x0 + 4.5F, height + 1.8F, z0 + 4);
        if (shops) {
            for (int wall = 0; wall < 4; wall++) {
                float length = wall < 2 ? x1 - x0 : z1 - z0;
                int sign = pick(SIGNS);
                onWall(day, 0xFF4A5C80, false, x0, z0, x1, z1, wall, 0.8F, length - 0.8F, 0.6F, 2.7F, 0.06F);
                onWall(night, 0xFF8A6A40, true, x0, z0, x1, z1, wall, 0.8F, length - 0.8F, 0.6F, 2.7F, 0.1F);
                onWall(day, Shape.mix(sign, 0xFFFFFFFF, 0.25F), false, x0, z0, x1, z1, wall, length * 0.2F, length * 0.8F, 3, 3.7F, 0.25F);
                onWall(night, sign, true, x0, z0, x1, z1, wall, length * 0.2F, length * 0.8F, 3, 3.7F, 0.3F);
            }
        }
        windows(x0, z0, x1, z1, shops ? 4.3F : 1.4F, height, 0.4F);
    }

    private void tower(float x, float z, float size) {
        float base = 6 + random.nextInt(3) * 3;
        int color = pick(GLASS_WALLS);
        house(x, z, x + size, z + size, base, pick(WALLS), true);
        float inset = 2.5F + random.nextInt(3);
        float height = 38 + random.nextInt(14) * 3.4F;
        float x1 = x + size - inset;
        float z1 = z + size - inset;
        solid(x + inset, z + inset, x1, z1, height);
        day.box(color, x + inset, base, z + inset, x1, height, z1);
        windows(x + inset, z + inset, x1, z1, base + 1, height, 0.5F);
        if (random.nextBoolean()) {
            day.block(Shape.scale(color, 1.2F), Shape.scale(color, 1.3F), x + inset, height, z + inset, x1, height + 9, z1, x + size / 2 - 2, z + size / 2 - 2, x + size / 2 + 2, z + size / 2 + 2);
        } else {
            day.box(Shape.scale(color, 0.8F), x + inset + 3, height, z + inset + 3, x1 - 3, height + 5, z1 - 3);
            day.column(0xFFE8EDF2, 5, x + size / 2, z + size / 2, height + 5, 0.4F, height + 20, 0.05F);
            night.glow(0xFFFF4050, x + size / 2 - 0.5F, height + 19, z + size / 2 - 0.5F, x + size / 2 + 0.5F, height + 20, z + size / 2 + 0.5F);
        }
        int sign = pick(SIGNS);
        for (int wall = 0; wall < 4; wall++) {
            onWall(night, sign, true, x + inset, z + inset, x1, z1, wall, 0, size - 2 * inset, height - 0.8F, height, 0.12F);
        }
    }

    private void cottage(float x, float z) {
        float width = 8 + random.nextInt(2);
        float depth = 7 + random.nextInt(2);
        float height = 3.6F + random.nextInt(2) * 3;
        int color = pick(WALLS);
        int roof = random.nextBoolean() ? 0xFFD9655B : 0xFF5E7FA6;
        solid(x, z, x + width, z + depth, height + 2);
        day.box(color, x, 0.2F, z, x + width, height, z + depth);
        windows(x, z, x + width, z + depth, 1.2F, height + 0.3F, 0.5F);
        float middle = z + depth / 2;
        day.face(roof, x - 0.5F, height, z + depth + 0.5F, x + width + 0.5F, height, z + depth + 0.5F, x + width + 0.5F, height + 2.6F, middle, x - 0.5F, height + 2.6F, middle);
        day.face(roof, x + width + 0.5F, height, z - 0.5F, x - 0.5F, height, z - 0.5F, x - 0.5F, height + 2.6F, middle, x + width + 0.5F, height + 2.6F, middle);
        day.face(color, x + width, height, z + depth, x + width, height, z, x + width, height + 2.5F, middle, x + width, height + 2.5F, middle);
        day.face(color, x, height, z, x, height, z + depth, x, height + 2.5F, middle, x, height + 2.5F, middle);
        if (random.nextBoolean()) {
            tree(x + width + 1.5F, z + depth + 1.2F);
        }
    }

    private void tree(float x, float z) {
        solid(x - 0.3F, z - 0.3F, x + 0.3F, z + 0.3F, 3);
        float size = 1.5F + random.nextFloat();
        day.column(0xFF9A7258, 6, x, z, 0.2F, 0.3F, 2.6F, 0.22F);
        int color = pick(LEAVES);
        day.ball(color, 7, x, 2.4F + size, z, size);
        day.ball(Shape.scale(color, 1.1F), 6, x + size * 0.5F, 2.6F + size * 1.5F, z - size * 0.3F, size * 0.65F);
    }

    private void palm(float x, float z) {
        solid(x - 0.25F, z - 0.25F, x + 0.25F, z + 0.25F, 5);
        float height = 5.5F + random.nextFloat() * 2;
        day.column(0xFFC79B72, 6, x, z, -0.1F, 0.3F, height, 0.18F);
        for (int i = 0; i < 7; i++) {
            double angle = Math.PI * 2 * i / 7 + random.nextFloat() * 0.4;
            float sin = (float) Math.sin(angle);
            float cos = (float) Math.cos(angle);
            int color = pick(LEAVES);
            float midX = x + sin * 1.7F;
            float midZ = z + cos * 1.7F;
            day.face(color, x, height, z, midX + cos * 0.5F, height + 0.5F, midZ - sin * 0.5F, x + sin * 3.2F, height - 0.7F, z + cos * 3.2F, midX - cos * 0.5F, height + 0.5F, midZ + sin * 0.5F);
        }
    }

    private void park(float x, float z, float size) {
        day.ground(0xFFEBD8B0, x + size / 2 - 1.2F, z, x + size / 2 + 1.2F, z + size, 0.26F);
        day.ground(0xFFEBD8B0, x, z + size / 2 - 1.2F, x + size, z + size / 2 + 1.2F, 0.26F);
        day.column(0xFFD8D3D8, 14, x + size / 2, z + size / 2, 0.2F, 4.4F, 0.7F, 4.2F);
        day.column(0xFF6FD3E8, 14, x + size / 2, z + size / 2, 0.7F, 3.8F, 0.75F, 3.8F);
        solid(x + size / 2 - 3.6F, z + size / 2 - 3.6F, x + size / 2 + 3.6F, z + size / 2 + 3.6F, 0.8F);
        for (int i = 0; i < 11; i++) {
            float tx = x + 2 + random.nextFloat() * (size - 4);
            float tz = z + 2 + random.nextFloat() * (size - 4);
            if (Math.abs(tx - x - size / 2) > 3 && Math.abs(tz - z - size / 2) > 3) {
                tree(tx, tz);
            }
        }
    }

    private void harbor(float x, float z, float size) {
        int[] colors = {0xFFE98B5B, 0xFF4F9AA8, 0xFFF2C14E, 0xFFB65F7A, 0xFF7C93C9};
        for (int row = 0; row < 3; row++) {
            for (int i = 0; i < 3; i++) {
                float cx = x + 1 + i * 8.6F;
                float cz = z + 2 + row * 8.5F;
                int stack = random.nextInt(4);
                if (stack == 0) {
                    continue;
                }
                solid(cx, cz, cx + 7, cz + 2.8F, stack * 2.9F);
                for (int level = 0; level < stack; level++) {
                    int color = pick(colors);
                    day.box(color, cx, 0.2F + level * 2.9F, cz, cx + 7, 3 + level * 2.9F, cz + 2.8F);
                    for (int rib = 1; rib < 7; rib++) {
                        onWall(day, Shape.scale(color, 0.8F), false, cx, cz, cx + 7, cz + 2.8F, 0, rib - 0.1F, rib + 0.1F, 0.4F + level * 2.9F, 2.8F + level * 2.9F, 0.04F);
                    }
                }
            }
        }
        // A crane that looks over them.
        float legs = x + size - 2;
        solid(legs - 0.6F, z - 0.4F, legs + 0.6F, z + 0.8F, 20);
        day.box(0xFFF2C14E, legs - 0.5F, 0.2F, z - 0.3F, legs + 0.5F, 22, z + 0.7F);
        day.box(0xFFF2C14E, legs - 16, 20.4F, z - 0.1F, legs + 5, 21.4F, z + 0.5F);
        day.box(0xFF4B5266, legs - 12, 12, z + 0.1F, legs - 11.8F, 20.4F, z + 0.3F);
    }

    /** The landmark in the middle: a mast with rings that shine at night. */
    private void plaza(float x, float z) {
        day.column(0xFFE8EDF2, 16, x, z, 0.2F, 10, 0.8F, 9.4F);
        solid(x - 3.4F, z - 3.4F, x + 3.4F, z + 3.4F, 100);
        day.column(0xFFF4F6FB, 10, x, z, 0.8F, 4.4F, 30, 1.8F);
        day.column(0xFFF4F6FB, 10, x, z, 30, 1.8F, 96, 0.4F);
        float[][] rings = {{40, 6}, {50, 8}, {60, 5}};
        for (float[] ring : rings) {
            day.column(0xFF63D8E0, 14, x, z, ring[0] - 1, ring[1] - 1.2F, ring[0], ring[1]);
            day.column(0xFFF4F6FB, 14, x, z, ring[0], ring[1], ring[0] + 2, ring[1] - 0.6F);
            for (int i = 0; i < 14; i++) {
                double from = Math.PI * 2 * i / 14;
                double to = Math.PI * 2 * (i + 1) / 14;
                float r = ring[1] + 0.1F;
                night.bright(i % 2 == 0 ? 0xFF3FE6F0 : 0xFFFF5FA8, x + (float) Math.sin(from) * r, ring[0] - 0.2F, z + (float) Math.cos(from) * r,
                        x + (float) Math.sin(to) * r, ring[0] - 0.2F, z + (float) Math.cos(to) * r,
                        x + (float) Math.sin(to) * r, ring[0] + 0.7F, z + (float) Math.cos(to) * r,
                        x + (float) Math.sin(from) * r, ring[0] + 0.7F, z + (float) Math.cos(from) * r);
            }
        }
        night.glow(0xFFFFE14D, x - 0.6F, 95, z - 0.6F, x + 0.6F, 97, z + 0.6F);
    }

    private void garage(float x, float z, float size) {
        house(x + 1, z + 1, x + size - 1, z + 14, 7, 0xFFFFB86B, false);
        for (int door = 0; door < 3; door++) {
            onWall(day, 0xFF4B5266, false, x + 1, z + 1, x + size - 1, z + 14, 0, 1.5F + door * 8, 7.5F + door * 8, 0.2F, 4.4F, 0.1F);
        }
        onWall(day, 0xFF3FB7C4, false, x + 1, z + 1, x + size - 1, z + 14, 0, 4, size - 6, 5, 6.4F, 0.2F);
        onWall(night, 0xFF3FE6F0, true, x + 1, z + 1, x + size - 1, z + 14, 0, 4, size - 6, 5, 6.4F, 0.25F);
        day.ground(0xFF6A6F85, x, z + 14, x + size, z + size + WALK, 0.26F);
        for (int i = 0; i < 4; i++) {
            day.column(0xFF3A3D4C, 9, x + 2 + i * 1.3F, z + 16, 0.26F, 0.6F, 0.7F + i % 2 * 0.4F, 0.6F);
        }
    }

    private void beach() {
        day.face(SAND, -EDGE, -2.4F, SHORE + 8, SIZE + EDGE, -2.4F, SHORE + 8, SIZE + EDGE, -0.05F, SHORE - 6, -EDGE, -0.05F, SHORE - 6);
        day.ground(SAND, -EDGE, SIZE, SIZE + EDGE, SHORE - 6, -0.05F);
        for (int i = 0; i < 22; i++) {
            float x = 6 + i * 16.5F + random.nextFloat() * 5;
            if (Math.abs(x - PIER_X) < 10) {
                continue;
            }
            palm(x, SIZE + 4 + random.nextFloat() * 3);
            float px = x + 7;
            float pz = SIZE + 12 + random.nextFloat() * 10;
            if (Math.abs(px - PIER_X) > 10) {
                day.column(0xFFF4F6FB, 5, px, pz, -0.1F, 0.06F, 2.4F, 0.06F);
                day.column(pick(SIGNS), 8, px, pz, 2, 1.7F, 2.7F, 0.05F);
                day.block(0xFFE8EDF2, pick(WALLS), px - 0.6F, -0.05F, pz + 1.4F, px + 0.6F, 0.12F, pz + 3.4F, px - 0.6F, pz + 1.4F, px + 0.6F, pz + 3.4F);
            }
        }
        day.box(0xFFD9A77F, PIER_X - PIER_HALF, -0.3F, SIZE + 14, PIER_X + PIER_HALF, 0.02F, PIER_END);
        for (float z = SIZE + 15; z < PIER_END; z += 2) {
            day.ground(0xFFC08F69, PIER_X - PIER_HALF, z, PIER_X + PIER_HALF, z + 0.15F, 0.06F);
        }
        for (float z = SHORE; z < PIER_END; z += 6) {
            for (int side = -1; side <= 1; side += 2) {
                float x = PIER_X + side * (PIER_HALF - 0.2F);
                day.box(0xFFF4F6FB, x - 0.1F, -4, z, x + 0.1F, 1.1F, z + 0.2F);
                day.box(0xFFF4F6FB, x - 0.06F, 1, z, x + 0.06F, 1.15F, Math.min(z + 6, PIER_END));
                night.glow(pick(SIGNS), x - 0.15F, 1.1F, z - 0.05F, x + 0.15F, 1.4F, z + 0.25F);
            }
        }
        // The hut at the end, which the wheel turns behind.
        day.box(0xFFF2A48E, PIER_X - 5, 0, PIER_END, PIER_X + 5, 4, PIER_END + 8);
        day.block(0xFF63D8E0, 0xFF63D8E0, PIER_X - 5.6F, 4, PIER_END - 0.6F, PIER_X + 5.6F, 7, PIER_END + 8.6F, PIER_X - 1, PIER_END + 3, PIER_X + 1, PIER_END + 5);
    }

    private void scatterCells() {
        cells.add(new Spot(PIER_X, PIER_END - 4));
        while (cells.size() < CELLS) {
            float x = 4 + random.nextFloat() * (SIZE - 8);
            float z = 4 + random.nextFloat() * (SHORE - 14);
            boolean street = z < SIZE && (isRoad(x) || isRoad(z));
            if (!street && pushOut(x, z, 1.2F) == null && cells.stream().allMatch(cell -> Math.hypot(cell.x - x, cell.z - z) > 35)) {
                cells.add(new Spot(x, z));
            }
        }
    }
}
