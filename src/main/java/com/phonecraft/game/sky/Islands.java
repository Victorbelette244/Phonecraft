package com.phonecraft.game.sky;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Random;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/** The world of Skylots: islands in the sky, always the same for the same seed. Only what a player changed is saved. */
public final class Islands {
    public static final int SIZE = 96;
    public static final int HEIGHT = 56;
    public static final int MIDDLE = SIZE / 2;
    /** More changes than this may not fit in a saved game. */
    public static final int MAX_CHANGES = 12_000;
    static final int GROUND = 24;
    private static final int HOME_RADIUS = 13;
    private static final int TRIES = 400;
    private static final int COUNT = 11;
    private static final int GAP = 5;

    private enum Kind { HOME, GROVE, DUNE, STAR, EMBER }

    private record Island(int x, int y, int z, int radius, Kind kind) {}

    public final long seed;
    private final byte[] blocks = new byte[SIZE * HEIGHT * SIZE];
    private final byte[] original;
    private int changes;

    public Islands(long seed) {
        this.seed = seed;
        Random random = new Random(seed);
        List<Island> islands = new ArrayList<>();
        islands.add(new Island(MIDDLE, GROUND, MIDDLE, HOME_RADIUS, Kind.HOME));
        Kind[] others = {Kind.GROVE, Kind.DUNE, Kind.STAR, Kind.EMBER};
        for (int i = 0; i < TRIES && islands.size() < COUNT; i++) {
            int radius = 5 + random.nextInt(5);
            Island island = new Island(radius + 1 + random.nextInt(SIZE - 2 * radius - 2), GROUND - 6 + random.nextInt(14),
                    radius + 1 + random.nextInt(SIZE - 2 * radius - 2), radius, others[islands.size() % others.length]);
            if (islands.stream().allMatch(other -> Math.hypot(other.x - island.x, other.z - island.z) > other.radius + radius + GAP)) {
                islands.add(island);
            }
        }
        islands.forEach(island -> build(island, random));
        for (int step = 0; step < 2; step++) {
            for (int x = -1 - step; x <= 1 + step; x++) {
                for (int z = -1 - step; z <= 1 + step; z++) {
                    set(MIDDLE + x, GROUND + 1 - step, MIDDLE + z, Block.LAMP_FOOT);
                }
            }
        }
        set(MIDDLE, GROUND + 2, MIDDLE, Block.LAMP_FOOT);
        set(MIDDLE, GROUND + 3, MIDDLE, Block.LAMP);
        original = blocks.clone();
        changes = 0;
    }

    private void build(Island island, Random random) {
        double bend = random.nextDouble() * 6;
        double wave = random.nextDouble() * 6;
        int reach = island.radius + 2;
        for (int x = -reach; x <= reach; x++) {
            for (int z = -reach; z <= reach; z++) {
                double angle = Math.atan2(z, x);
                double edge = island.radius * (1 + 0.12 * Math.sin(angle * 3 + bend) + 0.08 * Math.sin(angle * 5 + wave));
                double share = Math.hypot(x, z) / edge;
                if (share >= 1) {
                    continue;
                }
                int hill = island.kind == Kind.HOME ? 0 : (int) Math.round((1 - share) * 2.4 * (0.5 + 0.5 * Math.sin(x * 0.5 + bend) * Math.cos(z * 0.45 + wave)));
                int depth = (int) (1 + Math.pow(1 - share, 0.6) * island.radius * 0.95 + random.nextDouble() * 1.6);
                int top = island.y + hill;
                for (int y = top; y > top - depth - hill && y > 0; y--) {
                    set(island.x + x, y, island.z + z, material(island.kind, top - y, random));
                }
            }
        }
        plant(island, random);
    }

    private static Block material(Kind kind, int depth, Random random) {
        double ore = random.nextDouble();
        if (kind == Kind.DUNE) {
            return depth < 3 ? Block.SAND : ore < 0.05 ? Block.AMBER : Block.SLATE;
        }
        if (kind == Kind.STAR) {
            return ore < (depth < 2 ? 0.02 : 0.06) ? Block.STARITE : Block.SLATE;
        }
        if (kind == Kind.EMBER) {
            return depth == 0 && ore < 0.7 ? Block.MOSS : ore > 0.88 ? Block.AMBER : Block.SLATE;
        }
        return depth == 0 ? Block.MOSS : depth < 3 ? Block.LOAM : ore < 0.05 ? Block.AMBER : Block.SLATE;
    }

    private void plant(Island island, Random random) {
        int area = island.radius * island.radius;
        for (int i = 0; i < area; i++) {
            int x = island.x + random.nextInt(island.radius * 2) - island.radius;
            int z = island.z + random.nextInt(island.radius * 2) - island.radius;
            int y = top(x, z);
            if (y < 0 || island.kind == Kind.HOME && Math.hypot(x - island.x, z - island.z) < 5) {
                continue;
            }
            double chance = random.nextDouble();
            Block below = get(x, y, z);
            switch (island.kind) {
                case HOME, EMBER -> {
                    if (below == Block.MOSS && chance < 0.05) {
                        tree(x, y + 1, z, 3 + random.nextInt(2), random);
                    } else if (below == Block.MOSS && chance < 0.07) {
                        set(x, y + 1, z, Block.GLOWCAP);
                    }
                }
                case GROVE -> {
                    if (below == Block.MOSS && chance < 0.14) {
                        tree(x, y + 1, z, 4 + random.nextInt(4), random);
                    }
                }
                case DUNE -> {
                    if (below == Block.SAND && chance < 0.05) {
                        for (int up = 1; up <= 2 + random.nextInt(3); up++) {
                            set(x, y + up, z, Block.PUFF);
                        }
                    }
                }
                case STAR -> {
                    if (below == Block.SLATE && chance < 0.08) {
                        for (int up = 1; up <= 1 + random.nextInt(3); up++) {
                            set(x, y + up, z, up == 1 ? Block.SLATE : Block.STARITE);
                        }
                    }
                }
            }
        }
    }

    /** A bent trunk under a flat crown, like an umbrella. */
    private void tree(int x, int y, int z, int height, Random random) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (get(x + dx, y, z + dz) == Block.TRUNK) {
                    return;
                }
            }
        }
        int bendX = random.nextInt(3) - 1;
        int bendZ = bendX == 0 ? random.nextInt(3) - 1 : 0;
        for (int up = 0; up < height; up++) {
            if (up == height - 2) {
                set(x, y + up, z, Block.TRUNK);
                x += bendX;
                z += bendZ;
            }
            set(x, y + up, z, Block.TRUNK);
        }
        int radius = height > 4 ? 3 : 2;
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                double distance = Math.hypot(dx, dz);
                if (distance < radius + 0.4) {
                    leaf(x + dx, y + height, z + dz);
                    if (distance > radius - 0.7) {
                        leaf(x + dx, y + height - 1, z + dz);
                    } else if (distance < radius - 1) {
                        leaf(x + dx, y + height + 1, z + dz);
                    }
                }
            }
        }
    }

    private void leaf(int x, int y, int z) {
        if (get(x, y, z) == Block.AIR) {
            set(x, y, z, Block.PETALS);
        }
    }

    private static boolean isInside(int x, int y, int z) {
        return x >= 0 && y >= 0 && z >= 0 && x < SIZE && y < HEIGHT && z < SIZE;
    }

    private static int index(int x, int y, int z) {
        return (y * SIZE + z) * SIZE + x;
    }

    public Block get(int x, int y, int z) {
        return isInside(x, y, z) ? Block.of(blocks[index(x, y, z)]) : Block.AIR;
    }

    /** Returns false where nothing can be. */
    public boolean set(int x, int y, int z, Block block) {
        if (!isInside(x, y, z)) {
            return false;
        }
        int at = index(x, y, z);
        if (original != null) {
            changes += (block.ordinal() != original[at] ? 1 : 0) - (blocks[at] != original[at] ? 1 : 0);
        }
        blocks[at] = (byte) block.ordinal();
        return true;
    }

    /** The height of the highest block of a column, or -1. */
    public int top(int x, int z) {
        for (int y = HEIGHT - 1; y >= 0; y--) {
            if (get(x, y, z) != Block.AIR) {
                return y;
            }
        }
        return -1;
    }

    /** Whether another place can still be changed and saved. */
    public boolean hasRoom() {
        return changes < MAX_CHANGES;
    }

    public int changes() {
        return changes;
    }

    // Saving: for each change, how far it is from the one before, and the block.

    public String save() {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(new DeflaterOutputStream(bytes))) {
            int last = 0;
            for (int i = 0; i < blocks.length; i++) {
                if (blocks[i] != original[i]) {
                    int step = i - last;
                    for (; step > 0x7F; step >>>= 7) {
                        out.writeByte(step & 0x7F | 0x80);
                    }
                    out.writeByte(step);
                    out.writeByte(blocks[i]);
                    last = i;
                }
            }
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return Base64.getEncoder().encodeToString(bytes.toByteArray());
    }

    /** Puts saved changes back. What can not be read stays as it was. */
    public void load(String saved) {
        System.arraycopy(original, 0, blocks, 0, blocks.length);
        changes = 0;
        try (DataInputStream in = new DataInputStream(new InflaterInputStream(new ByteArrayInputStream(Base64.getDecoder().decode(saved))))) {
            int at = 0;
            for (int next = in.read(); next >= 0; next = in.read()) {
                int step = next & 0x7F;
                for (int shift = 7; (next & 0x80) != 0 && shift < 28; shift += 7) {
                    next = in.readUnsignedByte();
                    step |= (next & 0x7F) << shift;
                }
                at += step;
                byte block = in.readByte();
                if (at >= blocks.length) {
                    return;
                }
                changes += blocks[at] == block ? 0 : 1;
                blocks[at] = (byte) Block.of(block).ordinal();
            }
        } catch (IOException | IllegalArgumentException e) {
            // An older or broken save: go on with what there is.
        }
    }

    public boolean sameAs(Islands other) {
        return Arrays.equals(blocks, other.blocks);
    }
}
