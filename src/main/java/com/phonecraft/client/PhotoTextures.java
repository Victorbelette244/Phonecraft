package com.phonecraft.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.phonecraft.PhoneCraft;
import com.phonecraft.client.app.gallery.Picture;
import com.phonecraft.data.Photo;
import com.phonecraft.network.Packets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;

/** Photos loaded from the server, kept as textures. The least recently shown ones are let go, and large ones sooner than thumbnails. */
public final class PhotoTextures {
    public static final int THUMB_WIDTH = 36;
    public static final int THUMB_HEIGHT = 48;
    /** Real pixels per unit of a thumbnail. */
    private static final int THUMB_SHARPNESS = 3;
    private static final int THUMBS_KEPT = 300;
    /** How many pixels the large photos can have together. Each takes four bytes in the game and four on the graphics card. */
    private static final int PIXELS_KEPT = 24_000_000;
    /** Room for the buttons beside and below a large photo. */
    private static final int BESIDE = 66;
    private static final int BELOW = 18;

    /** A large photo. The width is how wide apps show it. */
    private record Loaded(ResourceLocation texture, int width, int pixels) {}

    private static final LinkedHashMap<UUID, Loaded> LOADED = new LinkedHashMap<>(16, 0.75F, true);
    private static final LinkedHashMap<UUID, ResourceLocation> THUMBS = new LinkedHashMap<>(16, 0.75F, true);
    /** Also those of photos that were let go, so that pages do not change their layout again. */
    private static final Map<UUID, Integer> WIDTHS = new HashMap<>();
    private static final Set<UUID> REQUESTED = new HashSet<>();
    private static final Set<UUID> WALLPAPERS_REQUESTED = new HashSet<>();
    /** Changes when everything is let go, so that a photo that is still being decoded does not come after that. */
    private static int visit;

    private PhotoTextures() {}

    /** Only an upright phone has no room for more than the middle of a wide photo. */
    private static boolean showsWhole() {
        return Device.current().isTv() || AppArea.width() > AppArea.UPRIGHT_WIDTH;
    }

    /** How much of a photo the device in use shows. Until it has loaded, it counts as one from the camera. */
    private static int shownWidth(UUID photo) {
        return showsWhole() ? WIDTHS.getOrDefault(photo, Photo.WIDTH) : Photo.WIDTH;
    }

    /** The size of a photo when it is as large as fits, but not enlarged. */
    public static Area fit(UUID photo, int width, int height) {
        return fit(photo, Math.min(1, scale(photo, width, height)));
    }

    private static Area fit(UUID photo, float scale) {
        return new Area(0, 0, Math.round(shownWidth(photo) * scale), Math.round(Photo.HEIGHT * scale));
    }

    private static float scale(UUID photo, int width, int height) {
        return Math.min((float) width / shownWidth(photo), (float) height / Photo.HEIGHT);
    }

    /** Draws a photo in an area that has the shape given by {@link #fit}. */
    public static void draw(GuiGraphics graphics, UUID photo, Area area) {
        Loaded loaded = find(photo);
        if (loaded == null) {
            graphics.fill(area.x(), area.y(), area.x() + area.width(), area.y() + area.height(), Theme.field());
            return;
        }
        int shown = shownWidth(photo);
        graphics.blit(loaded.texture, area.x(), area.y(), area.width(), area.height(), (loaded.width - shown) / 2, 0, shown, Photo.HEIGHT,
                loaded.width, Photo.HEIGHT);
    }

    /** Draws a photo as large as the app area allows, with room below or beside it for buttons. */
    public static void drawLarge(GuiGraphics graphics, UUID photo) {
        draw(graphics, photo, large(photo));
    }

    /** Whether the photo gets larger with the buttons beside it than with the buttons below it. */
    private static boolean hasButtonsBeside(UUID photo) {
        return scale(photo, AppArea.width() - BESIDE, AppArea.height()) > scale(photo, AppArea.width(), AppArea.height() - BELOW);
    }

    /** Where {@link #drawLarge} puts the photo. */
    public static Area large(UUID photo) {
        boolean beside = hasButtonsBeside(photo);
        int width = AppArea.width() - (beside ? BESIDE : 0);
        int height = AppArea.height() - (beside ? 0 : BELOW);
        Area size = fit(photo, scale(photo, width, height));
        return new Area((width - size.width()) / 2, (height - size.height()) / 2, size.width(), size.height());
    }

    /** The place of one of the buttons that go with a large photo. */
    public static Area largeButton(UUID photo, int index, int count) {
        Area area = large(photo);
        if (hasButtonsBeside(photo)) {
            return new Area(area.x() + area.width() + 6, AppArea.height() / 2 - count * 11 + index * 22, 58, 18);
        }
        int width = area.width() / count;
        return new Area(area.x() + index * width + 1, area.y() + area.height() + 1, width - 2, 17);
    }

    /** Thumbnails all have the same shape, so they show the middle of a wide photo on every device. */
    public static void drawThumbnail(GuiGraphics graphics, UUID photo, int x, int y) {
        ResourceLocation thumb = THUMBS.get(photo);
        if (thumb == null) {
            request(photo);
            graphics.fill(x, y, x + THUMB_WIDTH, y + THUMB_HEIGHT, Theme.field());
        } else {
            graphics.blit(thumb, x, y, 0, 0, THUMB_WIDTH, THUMB_HEIGHT, THUMB_WIDTH, THUMB_HEIGHT);
        }
    }

    private static Loaded find(UUID photo) {
        Loaded loaded = LOADED.get(photo);
        if (loaded == null) {
            request(photo);
        }
        return loaded;
    }

    private static void request(UUID photo) {
        if (REQUESTED.add(photo)) {
            ClientPhone.send(number -> new Packets.LoadPhoto(number, photo));
        }
    }

    /** Fills an area with the middle of a photo that is someone's wallpaper. Returns false while it has not loaded. */
    public static boolean fillWithWallpaper(GuiGraphics graphics, UUID photo, Area area) {
        Loaded loaded = findWallpaper(photo);
        if (loaded == null) {
            return false;
        }
        float scale = Math.min((float) loaded.width / area.width(), (float) Photo.HEIGHT / area.height());
        float width = area.width() * scale;
        float height = area.height() * scale;
        graphics.blit(loaded.texture, area.x(), area.y(), area.width(), area.height(), (loaded.width - width) / 2, (Photo.HEIGHT - height) / 2,
                Math.round(width), Math.round(height), loaded.width, Photo.HEIGHT);
        return true;
    }

    /** The middle of someone's wallpaper as a tiny picture of 0xRRGGBB pixels, by row, or null while it has not loaded. */
    static int[] tinyWallpaper(UUID photo, int width, int height) {
        NativeImage image = findWallpaper(photo) == null ? null : image(photo);
        if (image == null) {
            return null;
        }
        float scale = Math.min((float) image.getWidth() / width, (float) image.getHeight() / height);
        int left = (int) (image.getWidth() - width * scale) / 2;
        int top = (int) (image.getHeight() - height * scale) / 2;
        int[] pixels = new int[width * height];
        for (int i = 0; i < pixels.length; i++) {
            int x = i % width;
            int y = i / width;
            pixels[i] = swapped(average(image, left + (int) (x * scale), top + (int) (y * scale), left + (int) ((x + 1) * scale), top + (int) ((y + 1) * scale)));
        }
        return pixels;
    }

    static boolean hasWallpaper(UUID photo) {
        return findWallpaper(photo) != null;
    }

    /** Anyone may see the wallpaper of a phone that someone holds, so this does not ask in the name of a phone. */
    private static Loaded findWallpaper(UUID photo) {
        Loaded loaded = LOADED.get(photo);
        if (loaded == null && WALLPAPERS_REQUESTED.add(photo)) {
            PacketDistributor.sendToServer(new Packets.LoadWallpaper(photo));
        }
        return loaded;
    }

    /** A photo to edit, or null while it has not loaded. */
    public static Picture picture(UUID photo) {
        NativeImage image = find(photo) == null ? null : image(photo);
        if (image == null) {
            return null;
        }
        int[] pixels = image.getPixelsRGBA();
        Arrays.setAll(pixels, i -> swapped(pixels[i]));
        return new Picture(image.getWidth(), image.getHeight(), pixels);
    }

    /** From 0xRRGGBB to 0xBBGGRR or back. */
    private static int swapped(int color) {
        return (color & 0xFF) << 16 | color & 0xFF00 | color >> 16 & 0xFF;
    }

    private static NativeImage image(UUID photo) {
        return Minecraft.getInstance().getTextureManager().getTexture(LOADED.get(photo).texture) instanceof DynamicTexture texture ? texture.getPixels() : null;
    }

    /** Decodes a photo in the background, and shows it once that is done. */
    public static void receive(UUID photo, byte[] data) {
        if (!Photo.isValid(data) || LOADED.containsKey(photo) && THUMBS.containsKey(photo)) {
            return;
        }
        int during = visit;
        CompletableFuture.supplyAsync(() -> Photo.pixels(data), Util.backgroundExecutor()).thenAcceptAsync(pixels -> {
            if (pixels != null && during == visit) {
                add(photo, Photo.size(data), pixels);
            }
        }, Minecraft.getInstance());
    }

    private static void add(UUID photo, Photo.Size size, int[] pixels) {
        REQUESTED.remove(photo);
        WALLPAPERS_REQUESTED.remove(photo);
        NativeImage full = new NativeImage(size.width(), size.height(), false);
        for (int i = 0; i < pixels.length; i++) {
            full.setPixelRGBA(i % size.width(), i / size.width(), 0xFF000000 | swapped(pixels[i]));
        }
        WIDTHS.put(photo, size.shownWidth());
        THUMBS.computeIfAbsent(photo, id -> register(id + "/thumb", thumbnail(full), true));
        if (THUMBS.size() > THUMBS_KEPT) {
            release(THUMBS.pollFirstEntry().getValue());
        }
        // Old photos have few pixels, which look better with hard edges.
        LOADED.put(photo, new Loaded(register(photo + "/full", full, size.height() > Photo.HEIGHT), size.shownWidth(), pixels.length));
        int kept = LOADED.values().stream().mapToInt(Loaded::pixels).sum();
        while (kept > PIXELS_KEPT) {
            Loaded oldest = LOADED.pollFirstEntry().getValue();
            kept -= oldest.pixels;
            release(oldest.texture);
        }
    }

    private static NativeImage thumbnail(NativeImage full) {
        NativeImage thumb = new NativeImage(THUMB_WIDTH * THUMB_SHARPNESS, THUMB_HEIGHT * THUMB_SHARPNESS, false);
        double width = (double) Photo.WIDTH * full.getHeight() / Photo.HEIGHT;
        int[] pixels = PhotoEncoder.shrink(full, (full.getWidth() - width) / 2, 0, width, full.getHeight(), thumb.getWidth(), thumb.getHeight());
        for (int i = 0; i < pixels.length; i++) {
            thumb.setPixelRGBA(i % thumb.getWidth(), i / thumb.getWidth(), 0xFF000000 | swapped(pixels[i]));
        }
        return thumb;
    }

    /** The average of some pixels, as 0xBBGGRR like in the image. */
    private static int average(NativeImage image, int left, int top, int right, int bottom) {
        int[] sums = new int[3];
        for (int y = top; y < bottom; y++) {
            for (int x = left; x < right; x++) {
                for (int channel = 0; channel < 3; channel++) {
                    sums[channel] += image.getPixelRGBA(x, y) >> 8 * channel & 0xFF;
                }
            }
        }
        int area = (right - left) * (bottom - top);
        return sums[2] / area << 16 | sums[1] / area << 8 | sums[0] / area;
    }

    /** Has photos that did not arrive requested once more: what a device may show changes with the library it has open. */
    static void askAgain() {
        REQUESTED.clear();
    }

    static void clear() {
        visit++;
        LOADED.values().forEach(loaded -> release(loaded.texture));
        THUMBS.values().forEach(PhotoTextures::release);
        LOADED.clear();
        THUMBS.clear();
        WIDTHS.clear();
        REQUESTED.clear();
        WALLPAPERS_REQUESTED.clear();
    }

    private static ResourceLocation register(String name, NativeImage image, boolean smooth) {
        ResourceLocation id = PhoneCraft.id("photo/" + name);
        DynamicTexture texture = new DynamicTexture(image);
        Minecraft.getInstance().getTextureManager().register(id, texture);
        texture.setFilter(smooth, false);
        return id;
    }

    private static void release(ResourceLocation texture) {
        Minecraft.getInstance().getTextureManager().release(texture);
    }
}
