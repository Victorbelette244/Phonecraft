package com.phonecraft.tv;

import com.phonecraft.network.Packets;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * A television's picture as it travels over the network: only the square tiles that changed, compressed, with 16 bits
 * per pixel. A tile is its index followed by its pixels.
 */
public final class TvTiles {
    private static final int SIZE = 16;
    private static final int BYTES = 2 + SIZE * SIZE * 2;

    private TvTiles() {}

    private static int columns(int width) {
        return Math.ceilDiv(width, SIZE);
    }

    /** Remembers what the others have, and sends what is different, as much as fits at a time. */
    public static final class Encoder {
        private final int width;
        private final int height;
        private final short[] sent;
        private final boolean[] known;
        /** Where to go on, so that all parts of a picture that changes everywhere get their turn. */
        private int next;
        private int budget = 64;

        public Encoder(int width, int height) {
            this.width = width;
            this.height = height;
            sent = new short[width * height];
            known = new boolean[columns(width) * columns(height)];
        }

        public boolean fits(int otherWidth, int otherHeight) {
            return width == otherWidth && height == otherHeight;
        }

        /** Returns null when nothing changed. */
        public byte[] encode(short[] picture) {
            List<Integer> changed = new ArrayList<>();
            for (int i = 0; i < known.length; i++) {
                int tile = (next + i) % known.length;
                if (!known[tile] || isDifferent(picture, tile)) {
                    changed.add(tile);
                }
            }
            if (changed.isEmpty()) {
                return null;
            }
            while (true) {
                List<Integer> now = changed.subList(0, Math.min(budget, changed.size()));
                byte[] packed = pack(picture, now);
                if (packed.length > Packets.MAX_TILES) {
                    budget = Math.max(1, now.size() / 2);
                    continue;
                }
                budget = Math.min(known.length, budget * 3 / 2 + 1);
                for (int tile : now) {
                    known[tile] = true;
                    eachRow(tile, (from, length) -> System.arraycopy(picture, from, sent, from, length));
                }
                next = (now.getLast() + 1) % known.length;
                return packed;
            }
        }

        private boolean isDifferent(short[] picture, int tile) {
            boolean[] different = {false};
            eachRow(tile, (from, length) ->
                    different[0] |= !Arrays.equals(picture, from, from + length, sent, from, from + length));
            return different[0];
        }

        private interface Row {
            void accept(int from, int length);
        }

        private void eachRow(int tile, Row row) {
            int left = tile % columns(width) * SIZE;
            int top = tile / columns(width) * SIZE;
            for (int y = top; y < Math.min(top + SIZE, height); y++) {
                row.accept(y * width + left, Math.min(SIZE, width - left));
            }
        }

        private byte[] pack(short[] picture, List<Integer> tiles) {
            ByteBuffer raw = ByteBuffer.allocate(tiles.size() * BYTES);
            for (int tile : tiles) {
                raw.putShort((short) tile);
                int start = raw.position();
                int[] y = {0};
                eachRow(tile, (from, length) -> {
                    for (int x = 0; x < length; x++) {
                        raw.putShort(start + (y[0] * SIZE + x) * 2, picture[from + x]);
                    }
                    y[0]++;
                });
                raw.position(start + BYTES - 2);
            }
            Deflater deflater = new Deflater(Deflater.BEST_SPEED);
            try {
                deflater.setInput(raw.array());
                deflater.finish();
                byte[] packed = new byte[Packets.MAX_TILES + 1];
                int length = deflater.deflate(packed);
                return Arrays.copyOf(packed, length);
            } finally {
                deflater.end();
            }
        }
    }

    public interface Pixel {
        void set(int x, int y, short color);
    }

    /** Reads tiles into a picture. What does not make sense is left out, because it comes from someone else's game. */
    public static void decode(byte[] packed, int width, int height, Pixel pixel) {
        int count = columns(width) * columns(height);
        byte[] raw = new byte[count * BYTES];
        int length;
        Inflater inflater = new Inflater();
        try {
            inflater.setInput(packed);
            length = inflater.inflate(raw);
        } catch (DataFormatException e) {
            return;
        } finally {
            inflater.end();
        }
        ByteBuffer tiles = ByteBuffer.wrap(raw, 0, length);
        while (tiles.remaining() >= BYTES) {
            int tile = tiles.getShort() & 0xFFFF;
            int left = tile % columns(width) * SIZE;
            int top = tile / columns(width) * SIZE;
            for (int i = 0; i < SIZE * SIZE; i++) {
                short color = tiles.getShort();
                int x = left + i % SIZE;
                int y = top + i / SIZE;
                if (x < width && y < height) {
                    pixel.set(x, y, color);
                }
            }
        }
    }
}
