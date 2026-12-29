package com.phonecraft.game.sky;

import java.util.Random;

/** Paints the pictures of the blocks, 16 by 16 pixels each, onto one square texture. */
public final class SkyPictures {
    private static final int TILE = 16;
    public static final int SIZE = TILE * IslandShape.TILES;

    private final int[] pixels = new int[SIZE * SIZE];
    private final Random random = new Random(7);

    private SkyPictures() {}

    /** The colors, with the top row first. */
    public static int[] paint() {
        SkyPictures pictures = new SkyPictures();
        pictures.speckled(0, 0x4FC9B0, 0x43B7A2, 0x67DBC0, 0x3AA593);
        pictures.speckled(2, 0x7A4A78, 0x6C3F6C, 0x8A5887, 0x5F365F);
        pictures.speckled(1, 0x7A4A78, 0x6C3F6C, 0x8A5887, 0x5F365F);
        for (int x = 0; x < TILE; x++) {
            int drop = 3 + (x * 7 % 5 + x % 3) / 2;
            for (int y = 0; y < drop; y++) {
                pictures.set(1, x, y, y == drop - 1 ? 0x3AA593 : (x + y) % 5 == 0 ? 0x67DBC0 : 0x4FC9B0);
            }
        }
        pictures.layered(3, 0x9C9AC4, 0x8B89B5, 0xACAAD2);
        pictures.trunk();
        pictures.speckled(6, 0xF58A7B, 0xE87468, 0xFFA695, 0xFFC2AE);
        for (int i = 0; i < 26; i++) {
            pictures.clear(6, pictures.random.nextInt(TILE), pictures.random.nextInt(TILE));
        }
        pictures.boards();
        pictures.speckled(8, 0xF5E3B3, 0xEBD6A0, 0xFCEFC8, 0xE3CB92);
        pictures.pane();
        pictures.bricks();
        pictures.glowcap();
        pictures.speckled(12, 0xFFFFFF, 0xF1F5FF, 0xFFFFFF, 0xE3EBFB);
        pictures.gems(13, 0xFFB03B, 0xFFD98A, 0xD97F1E);
        pictures.gems(14, 0x7BE8FF, 0xF2FEFF, 0x4A8DF0);
        pictures.lamp();
        pictures.foot();
        return pictures.pixels;
    }

    private void set(int tile, int x, int y, int color) {
        pixels[(tile / IslandShape.TILES * TILE + y) * SIZE + tile % IslandShape.TILES * TILE + x] = 0xFF000000 | color;
    }

    private void clear(int tile, int x, int y) {
        pixels[(tile / IslandShape.TILES * TILE + y) * SIZE + tile % IslandShape.TILES * TILE + x] = 0;
    }

    /** Clusters of two pixels, so that it looks woven rather than noisy. */
    private void speckled(int tile, int... colors) {
        for (int y = 0; y < TILE; y++) {
            for (int x = 0; x < TILE; x++) {
                set(tile, x, y, colors[0]);
            }
        }
        for (int i = 0; i < 44; i++) {
            int x = random.nextInt(TILE);
            int y = random.nextInt(TILE);
            int color = colors[1 + random.nextInt(colors.length - 1)];
            set(tile, x, y, color);
            set(tile, (x + 1) % TILE, y, color);
        }
    }

    private void layered(int tile, int base, int dark, int light) {
        for (int y = 0; y < TILE; y++) {
            for (int x = 0; x < TILE; x++) {
                int wave = (int) Math.round(Math.sin(x * Math.PI / 8) * 1.2);
                int row = Math.floorMod(y + wave, 8);
                set(tile, x, y, row == 0 ? dark : row == 1 ? light : (x * 5 + y * 3) % 23 == 0 ? dark : base);
            }
        }
    }

    private void trunk() {
        for (int y = 0; y < TILE; y++) {
            for (int x = 0; x < TILE; x++) {
                set(4, x, y, x % 5 == 0 ? 0xC3B7D6 : (y + x * 3) % 7 == 0 ? 0xD6CCE4 : 0xE9E2F2);
                double ring = Math.hypot(x - 7.5, y - 7.5);
                set(5, x, y, ring > 7.4 ? 0xC3B7D6 : (int) ring % 3 == 0 ? 0xF7E9D8 : 0xEBD5BD);
            }
        }
        for (int x = 0; x < TILE; x++) {
            set(4, x, 4, 0xA99BC2);
            set(4, x, 12, 0xA99BC2);
        }
    }

    private void boards() {
        for (int y = 0; y < TILE; y++) {
            for (int x = 0; x < TILE; x++) {
                int board = x / 4;
                boolean gap = x % 4 == 3 || y == (board * 5 + 2) % 16;
                set(7, x, y, gap ? 0xB98E6E : (x + y * 2 + board) % 9 == 0 ? 0xDDB592 : 0xEBC7A5);
            }
        }
    }

    private void pane() {
        for (int y = 0; y < TILE; y++) {
            for (int x = 0; x < TILE; x++) {
                boolean frame = x == 0 || y == 0 || x == 15 || y == 15;
                boolean shine = (x + y == 9 || x + y == 10) && x > 2 && y > 2 || x + y == 21 && x > 8 && y > 8;
                if (frame || shine) {
                    set(9, x, y, frame ? 0xBFE9EE : 0xF2FFFF);
                }
            }
        }
    }

    private void bricks() {
        for (int y = 0; y < TILE; y++) {
            for (int x = 0; x < TILE; x++) {
                int row = y / 4;
                boolean gap = y % 4 == 3 || (x + row % 2 * 4) % 8 == 7;
                set(10, x, y, gap ? 0x66648F : y % 4 == 0 ? 0xB9B7DC : (row + (x + row % 2 * 4) / 8) % 3 == 0 ? 0x9391BE : 0xA3A1CC);
            }
        }
    }

    private void glowcap() {
        for (int y = 0; y < TILE; y++) {
            for (int x = 0; x < TILE; x++) {
                double ring = Math.hypot(x - 7.5, y - 7.5);
                set(11, x, y, ring < 3 ? 0xFFFBE0 : ring < 5.5 ? 0xFFE58F : (x + y) % 4 == 0 ? 0xFFC45C : 0xFFD173);
            }
        }
    }

    private void gems(int tile, int color, int light, int dark) {
        layered(tile, 0x9C9AC4, 0x8B89B5, 0xACAAD2);
        int[][] places = {{3, 3}, {10, 2}, {7, 8}, {2, 11}, {12, 11}};
        for (int[] place : places) {
            for (int y = -2; y <= 2; y++) {
                for (int x = -2; x <= 2; x++) {
                    if (Math.abs(x) + Math.abs(y) <= 2) {
                        set(tile, place[0] + x, place[1] + y, x + y < -1 ? light : x + y > 0 ? dark : color);
                    }
                }
            }
        }
    }

    private void lamp() {
        for (int y = 0; y < TILE; y++) {
            for (int x = 0; x < TILE; x++) {
                int star = Math.abs(x * 2 - 15) * Math.abs(y * 2 - 15);
                boolean frame = x == 0 || y == 0 || x == 15 || y == 15;
                set(15, x, y, frame ? 0x4A8DF0 : star < 16 ? 0xFFFFFF : star < 40 ? 0xBFF4FF : 0x7BE8FF);
            }
        }
    }

    private void foot() {
        for (int y = 0; y < TILE; y++) {
            for (int x = 0; x < TILE; x++) {
                boolean frame = x == 0 || y == 0 || x == 15 || y == 15;
                boolean line = x == 3 || y == 3 || x == 12 || y == 12;
                set(16, x, y, frame ? 0x3B3963 : line ? 0xFFD173 : 0x55538A);
            }
        }
    }
}
