package com.phonecraft.client.map;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Arrays;

/**
 * What one chunk looks like from outside. Each column is a list of runs from its top down: a run is a number of equal
 * blocks, or air below something. A run that is only a top gives the block after it another color from above.
 */
final class ChunkModel {
    static final int COLUMNS = 256;
    private static final int LENGTH = 0xFF;
    private static final int TOP = 1 << 8;
    private static final int AIR = 1 << 9;
    private static final int MAX_RUNS = 256 * 400;

    final int[] land;
    final short[] tops;
    /** Where the runs of each column start, and at the end their number. */
    final int[] starts;
    final int[] runs;

    private ChunkModel(int[] land, short[] tops, int[] starts, int[] runs) {
        this.land = land;
        this.tops = tops;
        this.starts = starts;
        this.runs = runs;
    }

    static int length(int run) {
        return run & LENGTH;
    }

    static boolean isTop(int run) {
        return (run & TOP) != 0;
    }

    static boolean isAir(int run) {
        return (run & AIR) != 0;
    }

    static int color(int run) {
        int red = run >>> 27;
        int green = run >> 21 & 63;
        int blue = run >> 16 & 31;
        return (red << 3 | red >> 2) << 16 | (green << 2 | green >> 4) << 8 | blue << 3 | blue >> 2;
    }


    boolean isSameAs(ChunkModel other) {
        return other != null && Arrays.equals(land, other.land) && Arrays.equals(tops, other.tops)
                && Arrays.equals(starts, other.starts) && Arrays.equals(runs, other.runs);
    }

    void write(DataOutputStream out) throws IOException {
        for (int i = 0; i < COLUMNS; i++) {
            out.writeInt(land[i]);
            out.writeShort(tops[i]);
            out.writeInt(starts[i + 1]);
        }
        for (int run : runs) {
            out.writeInt(run);
        }
    }

    static ChunkModel read(DataInputStream in) throws IOException {
        int[] land = new int[COLUMNS];
        short[] tops = new short[COLUMNS];
        int[] starts = new int[COLUMNS + 1];
        for (int i = 0; i < COLUMNS; i++) {
            land[i] = in.readInt();
            tops[i] = in.readShort();
            starts[i + 1] = in.readInt();
            if (starts[i + 1] < starts[i] || starts[i + 1] > MAX_RUNS) {
                throw new IOException("damaged map");
            }
        }
        int[] runs = new int[starts[COLUMNS]];
        for (int i = 0; i < runs.length; i++) {
            runs[i] = in.readInt();
        }
        return new ChunkModel(land, tops, starts, runs);
    }

    /** Collects the columns in order, each from its top down. */
    static final class Builder {
        private final int[] land = new int[COLUMNS];
        private final short[] tops = new short[COLUMNS];
        private final int[] starts = new int[COLUMNS + 1];
        private int[] runs = new int[1024];
        private int count;
        private int column;

        void begin(int land, int top) {
            this.land[column] = land;
            tops[column] = (short) top;
        }

        void end() {
            starts[++column] = count;
        }

        void air() {
            add(AIR);
        }

        void top(int color) {
            add(pack(color) | TOP);
        }

        void block(int color) {
            add(pack(color));
        }

        private static int pack(int color) {
            return (color >> 19 & 31) << 27 | (color >> 10 & 63) << 21 | (color >> 3 & 31) << 16;
        }

        private void add(int kind) {
            boolean top = (kind & TOP) != 0;
            if (!top && count > starts[column] && (runs[count - 1] & ~LENGTH) == kind && length(runs[count - 1]) < LENGTH) {
                runs[count - 1]++;
                return;
            }
            if (count == runs.length) {
                runs = Arrays.copyOf(runs, 2 * count);
            }
            runs[count++] = top ? kind : kind | 1;
        }

        ChunkModel build() {
            return new ChunkModel(land, tops, starts, Arrays.copyOf(runs, count));
        }
    }
}
