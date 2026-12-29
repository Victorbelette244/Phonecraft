package com.phonecraft.client;

import com.phonecraft.PhoneCraft;
import com.phonecraft.data.PhoneSettings;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

/** Pixel art backgrounds, 61 by 103 pixels, shown at double size on the home screen. */
public enum Wallpaper {
    DAY, SUNSET, NIGHT, NETHER, END, OCEAN;

    static final int WIDTH = 61;
    static final int HEIGHT = 103;

    private final ResourceLocation texture =
            PhoneCraft.id("textures/wallpaper/" + name().toLowerCase(Locale.ROOT) + ".png");

    /** Fills a display with the photo that was chosen, or else with one of these. */
    public static void draw(GuiGraphics graphics, PhoneSettings settings, int width, int height) {
        if (settings.photo().isEmpty() || !PhotoTextures.fillWithWallpaper(graphics, settings.photo().get(), new Area(0, 0, width, height))) {
            values()[settings.wallpaper()].draw(graphics, width, height);
        }
    }

    /** Fills a display with as much of the picture as fits, with square pixels of a whole number of units. */
    private void draw(GuiGraphics graphics, int width, int height) {
        int scale = Math.max(Math.ceilDiv(width, WIDTH), Math.ceilDiv(height, HEIGHT));
        graphics.blit(texture, 0, 0, width, height, (WIDTH * scale - width) / 2F, (HEIGHT * scale - height) * 0.7F,
                width, height, WIDTH * scale, HEIGHT * scale);
    }

    /** Draws the middle of the picture at its real size, so that every pixel stays square. */
    public void drawThumbnail(GuiGraphics graphics, int x, int y, int width, int height) {
        graphics.blit(texture, x, y, width, height, (WIDTH - width) / 2F, (HEIGHT - height) * 0.7F,
                width, height, WIDTH, HEIGHT);
    }
}
