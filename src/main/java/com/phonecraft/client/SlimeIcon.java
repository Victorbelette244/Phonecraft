package com.phonecraft.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.phonecraft.lua.AppManifest;
import java.io.IOException;
import java.io.InputStream;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;

/** The icon of the Slime app: the front of the game's slime, from the texture of the player's resource pack. */
final class SlimeIcon {
    private static final ResourceLocation TEXTURE = ResourceLocation.withDefaultNamespace("textures/entity/slime/slime.png");
    private static final int SIZE = AppManifest.ICON_SIZE;
    /** What shows through the slime. */
    private static final int BACKGROUND = 0xFF4A8F3F;
    /** How wide the texture is, before a resource pack makes it finer. */
    private static final int TEXTURE_WIDTH = 64;

    private SlimeIcon() {}

    /** Null when the texture is not there. */
    static NativeImage draw() {
        try (InputStream in = Minecraft.getInstance().getResourceManager().open(TEXTURE);
                NativeImage texture = NativeImage.read(in)) {
            NativeImage icon = new NativeImage(SIZE, SIZE, true);
            icon.fillRect(0, 0, SIZE, SIZE, BACKGROUND);
            face(icon, texture, 6, 22, 6, 2, 2); // the inner cube
            face(icon, texture, 34, 2, 2, 2, 4); // the eyes
            face(icon, texture, 34, 6, 2, 10, 4);
            face(icon, texture, 33, 9, 1, 8, 10); // the mouth
            face(icon, texture, 8, 8, 8, 0, 0); // the outer cube
            for (int i = 0; i < 2; i++) {
                for (int corner = 0; corner < 4; corner++) {
                    int right = corner % 2 * (SIZE - 1);
                    int bottom = corner / 2 * (SIZE - 1);
                    icon.setPixelRGBA(Math.abs(right - i), bottom, 0);
                    icon.setPixelRGBA(right, Math.abs(bottom - i), 0);
                }
            }
            return icon;
        } catch (IOException e) {
            return null;
        }
    }

    /** Draws a square of the texture twice as large as it is. */
    private static void face(NativeImage icon, NativeImage texture, int u, int v, int size, int left, int top) {
        double detail = texture.getWidth() / (double) TEXTURE_WIDTH;
        for (int y = 0; y < size * 2; y++) {
            for (int x = 0; x < size * 2; x++) {
                icon.blendPixel(left + x, top + y, texture.getPixelRGBA((int) ((u + x / 2.0) * detail), (int) ((v + y / 2.0) * detail)));
            }
        }
    }
}
