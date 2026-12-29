package com.phonecraft.client.map;

import com.mojang.blaze3d.platform.NativeImage;
import com.phonecraft.PhoneCraft;
import com.phonecraft.client.PhoneDraw;
import com.phonecraft.lua.DrawCommand;
import com.phonecraft.lua.PixelArt;
import com.phonecraft.map.Land;
import com.phonecraft.tv.MovingStructures;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;

/**
 * The explored world as a model on a table: seen at an angle, with the front of every wall and cliff, and shadows from
 * the west. This look follows the Diorama mod. Every pixel remembers its place, for clicks.
 */
public final class WorldPicture {
    private static final ResourceLocation ID = PhoneCraft.id("app_world");
    /** Pixels of the picture in one unit of the phone's screen. */
    private static final int DETAIL = 2;
    private static final long REFRESH_MILLIS = 250;
    /** For each zoom: pixels to a block, and how many blocks of the world one drawn block stands for. */
    private static final int[] SIZES = {1, 1, 1, 2, 4, 8};
    private static final int[] STEPS = {4, 2, 1, 1, 1, 1};
    /** The camera's angle: how much is left of the depth and of the height of a block. */
    private static final double DEPTH = 0.78;
    private static final double RISE = 0.62;
    /** What is this much higher or lower than the middle still shows when it stands outside of the picture. */
    private static final int HIGHEST = 130;
    private static final int LOWEST = 90;
    private static final int BASE = 6;
    private static final int SHADOW_LENGTH = 14;
    private static final double SIDE_LIGHT = 0.7;
    private static final double SHADOW_LIGHT = 0.62;

    private static final int UNKNOWN = 0x1B2030;
    private static final int SHADOW = 0x101830;
    private static final int ROUTE = 0xFFFFFF;
    private static final int ROUTE_DASH = 0xFFC21F;
    private static final int ROUTE_EDGE = 0x2A2F45;

    private static final String[] FLAG = {"00000..", "0888800", "0888880", "0888800", "07000..", "070....", "070....", "070...."};

    private DrawCommand.World shown;
    private DynamicTexture texture;
    private long drawnAt;
    private double cameraY = Double.NaN;

    private int width;
    private int height;
    private int[] pixels = {};
    /** The place of each pixel, as steps from the middle: x in the high half, z in the low half. */
    private int[] places = {};
    private int middleX;
    private int middleZ;
    private int step;
    private int size;
    private int turn;
    private int originX;
    private int originY;
    private int place;
    /** Where the points of the marks are in the picture. */
    private int[] markX = {};
    private int[] markY = {};

    public void draw(GuiGraphics graphics, DrawCommand.World world) {
        long now = System.currentTimeMillis();
        int middle = ExploredMap.landAt((int) Math.floor(world.centerX()), (int) Math.floor(world.centerZ()));
        double wantedY = Land.kind(middle) != Land.UNKNOWN ? Land.height(middle) / 2.0 : Double.isNaN(cameraY) ? 64 : cameraY;
        boolean moving = !(Math.abs(wantedY - cameraY) < 0.3);
        if (!world.equals(shown) || now - drawnAt > (moving ? 40 : REFRESH_MILLIS)) {
            cameraY = Double.isNaN(cameraY) || Math.abs(wantedY - cameraY) < 0.3 ? wantedY : Mth.lerp(0.25, cameraY, wantedY);
            if (texture == null || shown == null || shown.width() != world.width() || shown.height() != world.height()) {
                texture = new DynamicTexture(world.width() * DETAIL, world.height() * DETAIL, false);
                Minecraft.getInstance().getTextureManager().register(ID, texture); // This also frees the old one.
            }
            paint(world, now / REFRESH_MILLIS);
            NativeImage image = texture.getPixels();
            for (int i = 0; i < pixels.length; i++) {
                int color = pixels[i];
                image.setPixelRGBA(i % width, i / width, 0xFF000000 | (color & 0xFF) << 16 | color & 0xFF00 | color >> 16 & 0xFF);
            }
            texture.upload();
            shown = world;
            drawnAt = now;
        }
        graphics.blit(ID, world.x(), world.y(), world.width(), world.height(), 0, 0, width, height, width, height);
        names(graphics, world);
    }

    /** The names of the marks, below their points and inside of the picture. */
    private void names(GuiGraphics graphics, DrawCommand.World world) {
        for (int i = 0; i < world.marks().size(); i++) {
            String name = world.marks().get(i).name();
            int x = markX[i] / DETAIL;
            int y = markY[i] / DETAIL + 2;
            if (name.isEmpty() || x < 0 || y < 0 || x >= world.width() || y > world.height() - 10) {
                continue;
            }
            Component text = Component.literal(name);
            int textWidth = PhoneDraw.width(text);
            int left = world.x() + Math.clamp(x - textWidth / 2, 2, Math.max(2, world.width() - textWidth - 2));
            graphics.fill(left - 2, world.y() + y, left + textWidth + 2, world.y() + y + 10, 0xC01B2030);
            PhoneDraw.scaled(graphics, text, left, world.y() + y + 1, 1, 0xFFFFFFFF);
        }
    }

    /** The world's x, height and z at a point of the phone's screen, and the mark there counted from 1. Or null. */
    public int[] placeAt(int x, int y) {
        if (shown == null || x < shown.x() || y < shown.y() || x >= shown.x() + shown.width() || y >= shown.y() + shown.height()) {
            return null;
        }
        for (int i = shown.marks().size() - 1; i >= 0; i--) {
            int left = markX[i] / DETAIL + shown.x();
            int bottom = markY[i] / DETAIL + shown.y();
            if (Math.abs(x - left) <= 5 && y <= bottom + 1 && y >= bottom - 11) {
                DrawCommand.Mark mark = shown.marks().get(i);
                return new int[] {mark.x(), Math.floorDiv(Land.height(ExploredMap.landAt(mark.x(), mark.z())), 2), mark.z(), i + 1};
            }
        }
        int found = places[(y - shown.y()) * DETAIL * width + (x - shown.x()) * DETAIL];
        if (found == Integer.MIN_VALUE) {
            return null;
        }
        int worldX = (middleX + (found >> 16)) * step + step / 2;
        int worldZ = (middleZ + (short) found) * step + step / 2;
        return new int[] {worldX, Math.floorDiv(Land.height(ExploredMap.landAt(worldX, worldZ)), 2), worldZ, 0};
    }

    public void close() {
        if (texture != null) {
            Minecraft.getInstance().getTextureManager().release(ID);
            texture = null;
            shown = null;
        }
    }

    // Where things are. In the picture, u goes to the right and v comes to the front.

    private int worldX(int u, int v) {
        return (middleX + switch (turn) {
            case 0 -> u;
            case 1 -> -v;
            case 2 -> -u;
            default -> v;
        }) * step + step / 2;
    }

    private int worldZ(int u, int v) {
        return (middleZ + switch (turn) {
            case 0 -> v;
            case 1 -> u;
            case 2 -> -v;
            default -> -u;
        }) * step + step / 2;
    }

    /** Turns a direction in the world to one in the picture. */
    private double across(double x, double z) {
        return switch (turn) {
            case 0 -> x;
            case 1 -> z;
            case 2 -> -x;
            default -> -z;
        };
    }

    private double forward(double x, double z) {
        return switch (turn) {
            case 0 -> z;
            case 1 -> -x;
            case 2 -> -z;
            default -> x;
        };
    }

    private double pixelX(double x, double z) {
        return originX + (across(x / step - middleX - 0.5, z / step - middleZ - 0.5) + 0.5) * size;
    }

    private double pixelY(double x, double y, double z) {
        return originY + (forward(x / step - middleX - 0.5, z / step - middleZ - 0.5) + 0.5) * size * DEPTH - rise(y);
    }

    private int rise(double y) {
        return (int) Math.round((y - cameraY) * size * RISE / step);
    }

    private static int topAt(int x, int z) {
        ChunkModel chunk = ExploredMap.chunkAt(x, z);
        return chunk == null ? Integer.MIN_VALUE / 2 : chunk.tops[(z & 15) * 16 + (x & 15)];
    }

    // Drawing

    private void paint(DrawCommand.World world, long clock) {
        width = world.width() * DETAIL;
        height = world.height() * DETAIL;
        if (pixels.length != width * height) {
            pixels = new int[width * height];
            places = new int[width * height];
        }
        size = SIZES[world.zoom() - 1];
        step = STEPS[world.zoom() - 1];
        turn = world.turn();
        middleX = Math.floorDiv((int) Math.floor(world.centerX()), step);
        middleZ = Math.floorDiv((int) Math.floor(world.centerZ()), step);
        Arrays.fill(pixels, UNKNOWN);
        Arrays.fill(places, Integer.MIN_VALUE);
        originX = 0;
        originY = 0;
        originX = (int) Math.round(width / 2.0 - pixelX(world.centerX(), world.centerZ()));
        originY = (int) Math.round(height / 2.0 - pixelY(world.centerX(), cameraY, world.centerZ()));

        double row = size * DEPTH;
        int first = (int) Math.floor((-originY - rise(cameraY + LOWEST)) / row) - 1;
        int last = (int) Math.ceil((height - originY + rise(cameraY + HIGHEST)) / row) + 1;
        int left = Math.floorDiv(-originX, size);
        int right = Math.floorDiv(width - originX, size);
        for (int v = first; v <= last; v++) {
            int back = originY + (int) Math.round(v * row);
            int front = originY + (int) Math.round((v + 1) * row);
            for (int u = left; u <= right; u++) {
                column(u, v, back, front);
            }
        }
        marks(world.marks());
        if (Navigator.isActive()) {
            route(clock);
        }
        player();
    }

    /** Draws a column of blocks from the bottom up, so that what is higher hides what is below it. */
    private void column(int u, int v, int back, int front) {
        int x = worldX(u, v);
        int z = worldZ(u, v);
        ChunkModel chunk = ExploredMap.chunkAt(x, z);
        if (chunk == null) {
            return;
        }
        int index = (z & 15) * 16 + (x & 15);
        int top = chunk.tops[index];
        if (back - rise(top) >= height) {
            return;
        }
        place = Math.floorDiv(x, step) - middleX << 16 | Math.floorDiv(z, step) - middleZ & 0xFFFF;
        int pixelX = originX + u * size;
        // The sun stands in the west: everything lower than this is in a shadow.
        int shadow = Integer.MIN_VALUE;
        for (int i = 1; i <= (size == 1 ? 4 : SHADOW_LENGTH); i++) {
            shadow = Math.max(shadow, topAt(worldX(u - i, v), worldZ(u - i, v)) - i * step);
        }
        int first = chunk.starts[index];
        int last = chunk.starts[index + 1];
        int y = top;
        for (int i = first; i < last; i++) {
            y -= ChunkModel.length(chunk.runs[i]);
        }
        if (last > first) {
            // The model has a base, which shows at the edge of what is known.
            fill(pixelX, front - rise(y), front - rise(y - BASE), lit(ChunkModel.color(chunk.runs[last - 1]), SIDE_LIGHT * 0.6));
        }
        for (int i = last - 1; i >= first; i--) {
            int run = chunk.runs[i];
            if (ChunkModel.isAir(run)) {
                y += ChunkModel.length(run);
            } else if (ChunkModel.isTop(run)) {
                double light = 1 + noise(x, y, z);
                fill(pixelX, back - rise(y), front - rise(y), lit(ChunkModel.color(run), y <= shadow ? light * SHADOW_LIGHT : light));
            } else if (size == 1) {
                int bottom = y;
                y += ChunkModel.length(run);
                fill(pixelX, front - rise(y), front - rise(bottom), lit(ChunkModel.color(run), y <= shadow ? SIDE_LIGHT * 0.8 : SIDE_LIGHT));
            } else {
                for (int j = ChunkModel.length(run); j > 0; j--) {
                    y++;
                    double light = SIDE_LIGHT + noise(x, y, z);
                    fill(pixelX, front - rise(y), front - rise(y - 1), lit(ChunkModel.color(run), y <= shadow ? light * 0.8 : light));
                }
            }
        }
    }

    /** Makes blocks of the same kind a little different, as their textures would. */
    private static double noise(int x, int y, int z) {
        int hash = (x * 73428767 ^ y * 9122941 ^ z * 43828921) * 0x9E3779B1;
        return ((hash >>> 24) - 128) / 128.0 * 0.05;
    }

    private static int lit(int color, double light) {
        return light <= 1 ? mix(SHADOW, color, light) : mix(color, 0xFFFFFF, light - 1);
    }

    private void fill(int left, int top, int bottom, int color) {
        int from = Math.max(0, left);
        int to = Math.min(width, left + size);
        for (int y = Math.max(0, top); y < Math.min(height, bottom); y++) {
            for (int i = y * width + from; i < y * width + to; i++) {
                pixels[i] = color;
                places[i] = place;
            }
        }
    }

    // What lies on the map. It is always visible, also behind a hill.

    private void route(long clock) {
        long[] path = Navigator.path();
        int spacing = Math.max(1, 3 * step / size);
        int radius = size == 1 ? 1 : 2;
        for (int pass = 0; pass < 2; pass++) {
            for (int i = Navigator.progress(); i < path.length; i += spacing) {
                double x = ChunkPos.getX(path[i]) + 0.5;
                double z = ChunkPos.getZ(path[i]) + 0.5;
                double y = Land.height(ExploredMap.landAt(ChunkPos.getX(path[i]), ChunkPos.getZ(path[i]))) / 2.0;
                boolean dash = Math.floorMod(i / spacing - clock, 5) < 2;
                dot((int) pixelX(x, z), (int) pixelY(x, y, z), pass == 0 ? radius + 1 : radius, pass == 0 ? ROUTE_EDGE : dash ? ROUTE_DASH : ROUTE);
            }
        }
        int left = (int) pixelX(Navigator.targetX() + 0.5, Navigator.targetZ() + 0.5) - 2;
        int bottom = groundY(Navigator.targetX(), Navigator.targetZ());
        for (int row = 0; row < FLAG.length * DETAIL; row++) {
            String colors = FLAG[row / DETAIL];
            for (int column = 0; column < colors.length() * DETAIL; column++) {
                int color = PixelArt.color(colors.charAt(column / DETAIL));
                if (color != 0) {
                    pixel(left + column, bottom - FLAG.length * DETAIL + row, color & 0xFFFFFF);
                }
            }
        }
    }

    /** The pixel row of the ground at a place. */
    private int groundY(int x, int z) {
        int land = ExploredMap.landAt(x, z);
        return (int) pixelY(x + 0.5, Land.kind(land) == Land.UNKNOWN ? cameraY : Land.height(land) / 2.0, z + 0.5);
    }

    /** A pin for each mark: a round head on a point. */
    private void marks(List<DrawCommand.Mark> marks) {
        markX = new int[marks.size()];
        markY = new int[marks.size()];
        for (int i = 0; i < marks.size(); i++) {
            DrawCommand.Mark mark = marks.get(i);
            markX[i] = (int) pixelX(mark.x() + 0.5, mark.z() + 0.5);
            markY[i] = groundY(mark.x(), mark.z());
            int color = mark.color() & 0xFFFFFF;
            for (int up = 0; up <= 21; up++) {
                for (int aside = -8; aside <= 8; aside++) {
                    double head = Math.hypot(aside, up - 13);
                    boolean point = up < 13 && Math.abs(aside) <= up * 0.5;
                    if (head <= 2.3) {
                        pixel(markX[i] + aside, markY[i] - up, 0xFFFFFF);
                    } else if (head <= 6 || point) {
                        pixel(markX[i] + aside, markY[i] - up, aside > 2 ? mix(color, SHADOW, 0.25) : color);
                    } else if (head <= 7.6 || up < 13 && Math.abs(aside) <= up * 0.5 + 1.5) {
                        pixel(markX[i] + aside, markY[i] - up, ROUTE_EDGE);
                    }
                }
            }
        }
    }

    private void dot(int x, int y, int radius, int color) {
        for (int dy = -radius; dy < radius; dy++) {
            for (int dx = -radius; dx < radius; dx++) {
                pixel(x + dx, y + dy, color);
            }
        }
    }

    /** An arrow that points where the player looks. */
    private void player() {
        LocalPlayer player = Minecraft.getInstance().player;
        double angle = Math.toRadians(MovingStructures.yaw(player));
        double lookX = across(-Math.sin(angle), Math.cos(angle));
        double lookY = forward(-Math.sin(angle), Math.cos(angle));
        int x = (int) pixelX(player.getX(), player.getZ());
        int y = (int) pixelY(player.getX(), player.getY(), player.getZ());
        for (int dy = -12; dy <= 12; dy++) {
            for (int dx = -12; dx <= 12; dx++) {
                double along = dx * lookX + dy * lookY;
                double aside = Math.abs(dy * lookX - dx * lookY);
                if (isInArrow(along, aside, 0)) {
                    pixel(x + dx, y + dy, 0xFFFFFF);
                } else if (isInArrow(along, aside, 2)) {
                    pixel(x + dx, y + dy, ROUTE_EDGE);
                }
            }
        }
    }

    private static boolean isInArrow(double along, double aside, double border) {
        return along <= 8 + border * 1.5 && aside <= (8 - along) * 0.42 + border && along >= -6 + (6 - aside) * 0.6 - border;
    }

    private void pixel(int x, int y, int color) {
        if (x >= 0 && y >= 0 && x < width && y < height) {
            pixels[y * width + x] = color;
        }
    }

    static int mix(int color, int other, double part) {
        int amount = (int) (part * 256);
        int redBlue = ((color & 0xFF00FF) * (256 - amount) + (other & 0xFF00FF) * amount) >>> 8 & 0xFF00FF;
        int green = ((color & 0xFF00) * (256 - amount) + (other & 0xFF00) * amount) >>> 8 & 0xFF00;
        return redBlue | green;
    }
}
